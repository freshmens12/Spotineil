package com.spotineil.core.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spotineil.core.model.SavedLyricLine
import com.spotineil.core.model.SavedLyricLinesFile
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

private val Context.lyricsOffsetsDataStore: DataStore<Preferences> by preferencesDataStore(name = "lyrics_offsets")
private val Context.savedLyricLinesDataStore: DataStore<Preferences> by preferencesDataStore(name = "saved_lyric_lines")

/**
 * The listener's own lyrics adjustments, kept on this phone only:
 * - a manual sync offset per song (mediaId → milliseconds), so lines that run early or late
 *   can be nudged back into place;
 * - the personal collection of saved lyric lines (see [SavedLyricLine]).
 *
 * Both are small JSON lists in DataStores — the same pattern as the saved EQ presets — so no
 * Room schema change is needed. Offsets clamp to ±30 seconds; the collection caps at the
 * newest [MAX_SAVED_LINES] entries.
 */
@Singleton
class LyricsSyncRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val json: Json,
) {
    private val offsetsStore = context.lyricsOffsetsDataStore
    private val linesStore = context.savedLyricLinesDataStore

    private val offsetSerializer = MapSerializer(String.serializer(), Long.serializer())

    /** Every song's sync offset (ms), by mediaId. Songs without an entry are in sync already. */
    val offsets: Flow<Map<String, Long>> = offsetsStore.data.map { prefs ->
        prefs[KEY_OFFSETS]?.let { text ->
            runCatching { json.decodeFromString(offsetSerializer, text) }.getOrNull()
        }.orEmpty()
    }

    fun offsetFor(mediaId: String?): Flow<Long> =
        offsets.map { map -> if (mediaId == null) 0L else map[mediaId] ?: 0L }

    /** Saves one song's offset; 0 removes the entry. Clamped to ±30 s. */
    suspend fun setOffset(mediaId: String, offsetMs: Long) {
        val clean = offsetMs.coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS)
        offsetsStore.edit { prefs ->
            val current = prefs[KEY_OFFSETS]?.let { text ->
                runCatching { json.decodeFromString(offsetSerializer, text) }.getOrNull()
            }.orEmpty().toMutableMap()
            if (clean == 0L) current.remove(mediaId) else current[mediaId] = clean
            prefs[KEY_OFFSETS] = json.encodeToString(offsetSerializer, current)
        }
    }

    /** The personal collection, newest first. */
    val savedLines: Flow<List<SavedLyricLine>> = linesStore.data.map { prefs ->
        prefs[KEY_LINES]?.let { SavedLyricLinesFile.decode(it) }.orEmpty()
    }

    /** Saves a line at the front of the collection (the same song+line again replaces the old one). */
    suspend fun saveLine(line: SavedLyricLine) {
        linesStore.edit { prefs ->
            val current = prefs[KEY_LINES]?.let { SavedLyricLinesFile.decode(it) }.orEmpty()
            val kept = current.filterNot {
                it.mediaId == line.mediaId && it.timeMs == line.timeMs && it.text == line.text
            }
            val next = (listOf(line) + kept).take(MAX_SAVED_LINES)
            prefs[KEY_LINES] = SavedLyricLinesFile.encode(next)
        }
    }

    /** Removes one saved line (by its [SavedLyricLine.createdAtEpochMs]). */
    suspend fun deleteLine(createdAtEpochMs: Long) {
        linesStore.edit { prefs ->
            val current = prefs[KEY_LINES]?.let { SavedLyricLinesFile.decode(it) }.orEmpty()
            prefs[KEY_LINES] = SavedLyricLinesFile.encode(current.filterNot { it.createdAtEpochMs == createdAtEpochMs })
        }
    }

    private companion object {
        val KEY_OFFSETS = stringPreferencesKey("offsets_json")
        val KEY_LINES = stringPreferencesKey("lines_json")
        const val MIN_OFFSET_MS = -30_000L
        const val MAX_OFFSET_MS = 30_000L
        const val MAX_SAVED_LINES = 500
    }
}
