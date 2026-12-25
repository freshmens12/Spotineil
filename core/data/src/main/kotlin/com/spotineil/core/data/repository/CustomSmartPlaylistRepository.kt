package com.spotineil.core.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spotineil.core.data.db.LikedMediaDao
import com.spotineil.core.data.db.PlayLogDao
import com.spotineil.core.data.db.UserPlaylistDao
import com.spotineil.core.model.CustomSmartPlaylist
import com.spotineil.core.model.CustomSmartPlaylistFile
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.SmartPlaylist
import com.spotineil.core.model.SmartPlaylistCandidate
import com.spotineil.core.model.filterSmartPlaylist
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.smartPlaylistsDataStore: DataStore<Preferences> by preferencesDataStore(name = "smart_playlists")

/**
 * Smart playlists on the phone: the person's own rule-based lists (kept as a small JSON list in a
 * DataStore, like the saved EQ curves) and the built-in lists worked out from Liked Songs and the
 * play log. No song list is ever stored — every list is computed when it is opened.
 */
@Singleton
class CustomSmartPlaylistRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val liked: LikedMediaDao,
    private val playlists: UserPlaylistDao,
    private val playLog: PlayLogRepository,
    private val playLogDao: PlayLogDao,
    private val json: Json,
) {
    private val store = context.smartPlaylistsDataStore

    /** The person's own smart playlists, in the order they were made. */
    val custom: Flow<List<CustomSmartPlaylist>> = store.data.map { prefs ->
        prefs[KEY_PLAYLISTS]?.let { CustomSmartPlaylistFile.decode(it) }.orEmpty()
    }

    /** Adds [playlist] or replaces the one with the same id. */
    suspend fun save(playlist: CustomSmartPlaylist) {
        store.edit { prefs ->
            val current = prefs[KEY_PLAYLISTS]?.let { CustomSmartPlaylistFile.decode(it) }.orEmpty()
            val next = if (current.any { it.id == playlist.id }) {
                current.map { if (it.id == playlist.id) playlist else it }
            } else {
                current + playlist
            }
            prefs[KEY_PLAYLISTS] = CustomSmartPlaylistFile.encode(next)
        }
    }

    suspend fun delete(id: String) {
        store.edit { prefs ->
            val current = prefs[KEY_PLAYLISTS]?.let { CustomSmartPlaylistFile.decode(it) }.orEmpty()
            prefs[KEY_PLAYLISTS] = CustomSmartPlaylistFile.encode(current.filterNot { it.id == id })
        }
    }

    /** The songs that match [playlist]'s rules right now. */
    suspend fun tracks(playlist: CustomSmartPlaylist, limit: Int = 100): List<PlayableMedia> {
        val candidates = candidates()
        val lastPlayed = playLog.lastPlayedAt()
        return filterSmartPlaylist(
            candidates.map { it.copy(lastPlayedAtMs = lastPlayed[it.media.mediaId]) },
            playlist.rules,
            System.currentTimeMillis(),
            limit,
        )
    }

    /** The songs of a built-in smart playlist, worked out from Liked Songs and the play log. */
    suspend fun builtInTracks(kind: SmartPlaylist, limit: Int = 100): List<PlayableMedia> = when (kind) {
        // Liked Songs, newest added first.
        SmartPlaylist.RecentlyAdded -> likedCandidates().map { it.media }.take(limit)
        // Liked Songs that are not in the play log.
        SmartPlaylist.NeverPlayed -> {
            val played = playLogDao.allPlayedMediaIds().toHashSet()
            likedCandidates().map { it.media }.filter { it.mediaId !in played }.take(limit)
        }
        SmartPlaylist.TopOfMonth -> playLog.topSongs(startOfMonth(), limit).map { it.media }
        SmartPlaylist.TopOfYear -> playLog.topSongs(startOfYear(), limit).map { it.media }
        SmartPlaylist.TopAllTime -> playLog.topSongs(0L, limit).map { it.media }
        // Played at least 2 times before 30 days ago, not since.
        SmartPlaylist.ForgottenGems -> playLog.forgotten(quietDays = 30, limit = limit).map { it.media }
    }

    /** Liked Songs first, then every playlist; the earliest added time wins for a song in several places. */
    private suspend fun candidates(): List<SmartPlaylistCandidate> {
        val byId = LinkedHashMap<String, SmartPlaylistCandidate>()
        fun put(row: SmartPlaylistCandidate) {
            val old = byId[row.media.mediaId]
            if (old == null || row.addedAtMs < old.addedAtMs) byId[row.media.mediaId] = row
        }
        liked.observe().first().forEach { row ->
            decode(row.json)?.let { put(SmartPlaylistCandidate(it, row.addedAt, null)) }
        }
        playlists.allItems().forEach { row ->
            decode(row.json)?.let { put(SmartPlaylistCandidate(it, row.addedAt, null)) }
        }
        return byId.values.sortedByDescending { it.addedAtMs }
    }

    private suspend fun likedCandidates(): List<SmartPlaylistCandidate> =
        liked.observe().first().mapNotNull { row -> decode(row.json)?.let { SmartPlaylistCandidate(it, row.addedAt, null) } }

    private fun decode(raw: String): PlayableMedia? =
        runCatching { json.decodeFromString(PlayableMedia.serializer(), raw) }.getOrNull()

    private fun startOfMonth(): Long = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun startOfYear(): Long = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private companion object {
        val KEY_PLAYLISTS = stringPreferencesKey("playlists_json")
    }
}
