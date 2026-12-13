package com.spotineil.core.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spotineil.core.model.SkipSegment
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

private val Context.skipSegmentsDataStore: DataStore<Preferences> by preferencesDataStore(name = "skip_segments")

/**
 * Per-song intro/outro skip settings, keyed by the song's stable uri (never its title, so two
 * songs sharing a title keep separate settings). Kept on this phone only, as small JSON like
 * the lyrics sync offsets. The on/off switches and the defaults live in the main settings;
 * this store only holds the per-song exceptions.
 */
@Singleton
class SkipSegmentsRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val json: Json,
) {
    private val store = context.skipSegmentsDataStore
    private val serializer = MapSerializer(String.serializer(), SkipSegment.serializer())

    /** Every saved per-song setting, by mediaId (uri). */
    val segments: Flow<Map<String, SkipSegment>> = store.data.map { prefs ->
        prefs[KEY]?.let { text ->
            runCatching { json.decodeFromString(serializer, text) }.getOrNull()
        }.orEmpty()
    }

    /** Saves one song's setting (title/artist are filled in by the caller for display). */
    suspend fun set(mediaId: String, segment: SkipSegment) {
        store.edit { prefs ->
            val current = read(prefs).toMutableMap()
            current[mediaId] = segment.copy(
                introMs = segment.introMs.coerceAtLeast(0),
                outroStartMs = segment.outroStartMs.coerceAtLeast(0),
            )
            prefs[KEY] = json.encodeToString(serializer, current)
        }
    }

    /** Forgets one song's setting (it falls back to the defaults again). */
    suspend fun clear(mediaId: String) {
        store.edit { prefs ->
            val current = read(prefs).toMutableMap()
            current.remove(mediaId)
            prefs[KEY] = json.encodeToString(serializer, current)
        }
    }

    private fun read(prefs: Preferences): Map<String, SkipSegment> =
        prefs[KEY]?.let { text ->
            runCatching { json.decodeFromString(serializer, text) }.getOrNull()
        }.orEmpty()

    private companion object {
        val KEY = stringPreferencesKey("segments_json")
    }
}
