package com.spotineil.core.data.repository

import android.content.Context
import android.net.Uri
import com.spotineil.core.data.db.FavoriteStationDao
import com.spotineil.core.data.db.FavoriteStationEntity
import com.spotineil.core.data.db.FollowedPodcastDao
import com.spotineil.core.data.db.FollowedPodcastEntity
import com.spotineil.core.data.db.LikedMediaDao
import com.spotineil.core.data.db.PlaylistFolderDao
import com.spotineil.core.data.db.PlaylistFolderEntity
import com.spotineil.core.data.db.LikedMediaEntity
import com.spotineil.core.data.db.RecentItemDao
import com.spotineil.core.data.db.RecentItemEntity
import com.spotineil.core.data.db.RecentSearchDao
import com.spotineil.core.data.db.RecentSearchEntity
import com.spotineil.core.data.db.UserPlaylistDao
import com.spotineil.core.data.db.UserPlaylistEntity
import com.spotineil.core.data.db.UserPlaylistItemEntity
import com.spotineil.core.model.AccentColor
import com.spotineil.core.model.AppLanguage
import com.spotineil.core.model.CustomSmartPlaylist
import com.spotineil.core.model.FollowedArtist
import com.spotineil.core.model.SavedEqPreset
import com.spotineil.core.model.ThemeMode
import com.spotineil.core.model.TransitionMode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Everything in the backup file. Each list keeps the stored JSON of its rows as is. */
@Serializable
data class SpotineilBackup(
    val format: Int = 1,
    val appVersion: String = "",
    val createdAt: Long = 0,
    val liked: List<Row> = emptyList(),
    val history: List<Row> = emptyList(),
    val stations: List<Row> = emptyList(),
    val podcasts: List<Row> = emptyList(),
    val searches: List<Row> = emptyList(),
    val playlists: List<PlaylistRow> = emptyList(),
    val playlistItems: List<PlaylistItemRow> = emptyList(),
    val settings: Map<String, String> = emptyMap(),
    val plays: List<PlayRow> = emptyList(),
    /** Equalizer curves the listener saved. */
    val eqPresets: List<SavedEqPreset> = emptyList(),
    /** The playing queue and where it got to, so playback follows the listener to another phone. */
    val queue: PersistedQueue? = null,
    /** Playlist folders; restored before the playlists so their folder links land. */
    val playlistFolders: List<FolderRow> = emptyList(),
    /** The person's own smart playlists (rules only, no song list). */
    val customSmartPlaylists: List<CustomSmartPlaylist> = emptyList(),
    /** Artists followed on the phone, for new-album news. */
    val followedArtists: List<FollowedArtistRow> = emptyList(),
) {
    @Serializable data class Row(val key: String, val json: String = "", val time: Long)
    // Covers are local picture files on the phone that made them, so coverPath is not in the backup.
    @Serializable data class PlaylistRow(val id: String, val name: String, val createdAt: Long, val updatedAt: Long, val source: String? = null, val folderId: String? = null)
    @Serializable data class FolderRow(val id: String, val name: String, val position: Int, val createdAt: Long)
    @Serializable data class PlayRow(val mediaId: String, val artist: String, val json: String, val playedAt: Long, val listenedMs: Long)
    @Serializable data class PlaylistItemRow(val playlistId: String, val mediaId: String, val position: Int, val json: String, val addedAt: Long)
    @Serializable data class FollowedArtistRow(
        val name: String,
        val channelId: String? = null,
        val imageUrl: String? = null,
        val followedAt: Long = 0L,
        val knownReleaseIds: List<String> = emptyList(),
        val lastCheckedAt: Long = 0L,
    )
}

/** What a restore brought back, for the message shown afterwards. */
data class RestoreSummary(val liked: Int, val playlists: Int, val history: Int)

/**
 * Backup & Restore: writes Liked Songs, playlists, history, saved stations, followed podcasts,
 * recent searches and settings to one JSON file the person picks, and reads it back on any phone.
 * Restoring adds to what is there (nothing is deleted).
 */
@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val liked: LikedMediaDao,
    private val recents: RecentItemDao,
    private val stations: FavoriteStationDao,
    private val podcasts: FollowedPodcastDao,
    private val searches: RecentSearchDao,
    private val playlists: UserPlaylistDao,
    private val playlistFolders: PlaylistFolderDao,
    private val customSmartPlaylists: CustomSmartPlaylistRepository,
    private val followedArtists: FollowedArtistsRepository,
    private val playLog: com.spotineil.core.data.db.PlayLogDao,
    private val settings: SettingsRepository,
    private val queueStore: QueuePersistenceRepository,
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }

    suspend fun export(target: Uri, appVersion: String) = withContext(Dispatchers.IO) {
        val text = exportJson(appVersion)
        val out = context.contentResolver.openOutputStream(target, "wt") ?: error("Cannot write the file")
        out.use { it.write(text.encodeToByteArray()) }
    }

    /** The same backup the file holds, as text: used by the panel account sync. */
    suspend fun exportJson(appVersion: String): String = withContext(Dispatchers.IO) {
        val s = settings.settings.first()
        val backup = SpotineilBackup(
            appVersion = appVersion,
            createdAt = System.currentTimeMillis(),
            liked = liked.observe().first().map { SpotineilBackup.Row(it.mediaId, it.json, it.addedAt) },
            history = recents.observe(Int.MAX_VALUE).first().map { SpotineilBackup.Row(it.key, it.json, it.playedAt) },
            stations = stations.observe().first().map { SpotineilBackup.Row(it.id, it.json, it.addedAt) },
            podcasts = podcasts.observe().first().map { SpotineilBackup.Row(it.feedUrl, it.json, it.followedAt) },
            searches = searches.observe(Int.MAX_VALUE).first().map { SpotineilBackup.Row(it.query, "", it.timestamp) },
            playlists = playlists.allPlaylists().map { SpotineilBackup.PlaylistRow(it.id, it.name, it.createdAt, it.updatedAt, it.source, it.folderId) },
            playlistFolders = playlistFolders.all().map { SpotineilBackup.FolderRow(it.id, it.name, it.position, it.createdAt) },
            customSmartPlaylists = customSmartPlaylists.custom.first(),
            followedArtists = followedArtists.followed.first().map {
                SpotineilBackup.FollowedArtistRow(it.name, it.channelId, it.imageUrl, it.followedAt, it.knownReleaseIds, it.lastCheckedAt)
            },
            playlistItems = playlists.allItems().map { SpotineilBackup.PlaylistItemRow(it.playlistId, it.mediaId, it.position, it.json, it.addedAt) },
            plays = playLog.all().map { SpotineilBackup.PlayRow(it.mediaId, it.artist, it.json, it.playedAt, it.listenedMs) },
            eqPresets = settings.eqPresets.first(),
            queue = runCatching { queueStore.load() }.getOrNull(),
            settings = mapOf(
                "theme" to s.themeMode.name,
                "accent" to s.accent.name,
                "language" to s.language.name,
                "dataSaver" to s.dataSaver.toString(),
                "reduceMotion" to s.reduceMotion.toString(),
                "transition" to s.transition.name,
            ),
        )
        json.encodeToString(SpotineilBackup.serializer(), backup)
    }

    suspend fun restore(source: Uri): RestoreSummary = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(source)?.use { it.readBytes().decodeToString() }
            ?: error("Cannot read the file")
        restoreJson(text)
    }

    /** True when this phone already has a library; a new phone has none and can take the account's. */
    suspend fun hasLocalLibrary(): Boolean = withContext(Dispatchers.IO) {
        liked.observe().first().isNotEmpty() || playlists.allPlaylists().isNotEmpty()
    }

    /**
     * Empties this phone's library, playlists and history. Settings stay: they belong to the phone,
     * not to the Google account. Used when the listener switches to a different Google account.
     */
    suspend fun clearLibrary() = withContext(Dispatchers.IO) {
        liked.clear()
        recents.clear()
        stations.clear()
        podcasts.clear()
        searches.clear()
        playlists.clearAllItems()
        playlists.clearPlaylists()
        playlists.clearFolders()
        // The person's own smart playlists are phone data like settings, so they are kept here.
        playLog.clear()
        queueStore.clear()
    }

    /**
     * Reads a backup back. [clearFirst] removes what is on this phone first, so the result is exactly
     * the account's library; without it the backup is added to what is already here.
     */
    suspend fun restoreJson(text: String, clearFirst: Boolean = false): RestoreSummary = withContext(Dispatchers.IO) {
        // Read first: a broken backup must fail before anything on the phone is deleted.
        val b = json.decodeFromString(SpotineilBackup.serializer(), text)
        if (clearFirst) clearLibrary()
        b.liked.forEach { liked.upsert(LikedMediaEntity(it.key, it.json, it.time)) }
        b.history.forEach { recents.upsert(RecentItemEntity(it.key, it.json, it.time)) }
        b.stations.forEach { stations.upsert(FavoriteStationEntity(it.key, it.json, it.time)) }
        b.podcasts.forEach { podcasts.upsert(FollowedPodcastEntity(it.key, it.json, it.time)) }
        b.searches.forEach { searches.upsert(RecentSearchEntity(it.key, it.time)) }
        // Folders first, so each playlist's folderId points at a folder that is already there.
        b.playlistFolders.forEach { playlistFolders.upsert(PlaylistFolderEntity(it.id, it.name, it.position, it.createdAt)) }
        b.playlists.forEach { playlists.upsertPlaylist(UserPlaylistEntity(it.id, it.name, it.createdAt, it.updatedAt, it.source, it.folderId)) }
        if (b.playlistItems.isNotEmpty()) {
            playlists.upsertItems(b.playlistItems.map { UserPlaylistItemEntity(it.playlistId, it.mediaId, it.position, it.json, it.addedAt) })
        }
        b.settings["theme"]?.let { v -> ThemeMode.entries.firstOrNull { it.name == v } }?.let { settings.setThemeMode(it) }
        b.settings["accent"]?.let { v -> AccentColor.entries.firstOrNull { it.name == v } }?.let { settings.setAccent(it) }
        b.settings["language"]?.let { v -> AppLanguage.entries.firstOrNull { it.name == v } }?.let { settings.setLanguage(it) }
        b.settings["dataSaver"]?.toBooleanStrictOrNull()?.let { settings.setDataSaver(it) }
        b.settings["reduceMotion"]?.toBooleanStrictOrNull()?.let { settings.setReduceMotion(it) }
        b.settings["transition"]?.let { v -> TransitionMode.entries.firstOrNull { it.name == v } }?.let { settings.setTransition(it) }
        // The queue the backup carries becomes this phone's saved queue: the normal startup
        // restore then brings it back paused, at the same place (songs still start from 0 when
        // tapped; only a restored queue resumes its position, as it already did on one phone).
        // On-device files (content://, file://) only exist on the phone that saved them, so
        // they are dropped here; if the current song is dropped, the position goes with it.
        b.queue?.let { saved ->
            val items = listOfNotNull(saved.queue.current) + saved.queue.upcoming
            val playable = items.filter { item ->
                val uri = item.media?.uri ?: item.uri
                !uri.startsWith("content://") && !uri.startsWith("file://")
            }
            if (playable.isEmpty()) {
                queueStore.clear()
            } else {
                val keptCurrent = playable.first()
                queueStore.save(
                    saved.source,
                    saved.queue.copy(current = keptCurrent, upcoming = playable.drop(1)),
                    if (keptCurrent == saved.queue.current) saved.positionMs else 0L,
                )
            }
        }
        // The person's own smart playlists: each one from the backup replaces the same id here.
        b.customSmartPlaylists.forEach { customSmartPlaylists.save(it) }
        // Followed artists: added to the ones already here (never removed).
        followedArtists.addAll(
            b.followedArtists.map {
                FollowedArtist(it.name, it.channelId, it.imageUrl, it.followedAt, it.lastCheckedAt, it.knownReleaseIds)
            },
        )
        // Curves already on this phone keep their place; the backup's are added.
        if (b.eqPresets.isNotEmpty()) settings.setEqPresets(settings.eqPresets.first() + b.eqPresets)
        // Listens already on this phone (same song at the same moment) are not added twice.
        val have = playLog.all().mapTo(HashSet()) { it.mediaId to it.playedAt }
        playLog.insertAll(b.plays.filter { (it.mediaId to it.playedAt) !in have }.map { com.spotineil.core.data.db.PlayLogEntity(mediaId = it.mediaId, artist = it.artist, json = it.json, playedAt = it.playedAt, listenedMs = it.listenedMs) })
        RestoreSummary(liked = b.liked.size, playlists = b.playlists.size, history = b.history.size)
    }
}
