package com.spotineil.core.data.db

import androidx.paging.PagingSource
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "recent_searches")
data class RecentSearchEntity(@PrimaryKey val query: String, val timestamp: Long)

@Entity(tableName = "library_items", primaryKeys = ["type", "id"])
data class LibraryItemEntity(
    val type: String,
    val id: String,
    val uri: String,
    val name: String,
    val subtitle: String,
    val creator: String,
    val imageUrl: String?,
    val addedAt: Long,
    /** Order as returned by Spotify (most recently added/played first). */
    val position: Int,
)

@Entity(tableName = "library_remote_keys")
data class LibraryRemoteKeyEntity(
    @PrimaryKey val type: String,
    /** Offset or cursor of the next page; null when the end was reached. */
    val nextKey: String?,
    val lastUpdated: Long,
)

/** Generic offline-first cache of serialized domain objects (home feed, detail pages, profile). */
@Entity(tableName = "cached_responses")
data class CachedResponseEntity(@PrimaryKey val key: String, val json: String, val updatedAt: Long)

@Entity(tableName = "lyrics_cache")
data class LyricsEntity(
    @PrimaryKey val trackKey: String,
    val synced: String?,
    val plain: String?,
    val instrumental: Boolean,
    val notFound: Boolean,
    val updatedAt: Long,
)

@Dao
interface RecentSearchDao {
    @Query("SELECT * FROM recent_searches ORDER BY timestamp DESC LIMIT :limit")
    fun observe(limit: Int): Flow<List<RecentSearchEntity>>

    @Upsert
    suspend fun upsert(entity: RecentSearchEntity)

    @Query("DELETE FROM recent_searches WHERE `query` = :query")
    suspend fun delete(query: String)

    @Query("DELETE FROM recent_searches WHERE `query` NOT IN (SELECT `query` FROM recent_searches ORDER BY timestamp DESC LIMIT :keep)")
    suspend fun trim(keep: Int)

    @Query("DELETE FROM recent_searches")
    suspend fun clear()
}

@Dao
interface LibraryDao {
    @Query("SELECT * FROM library_items WHERE type = :type ORDER BY position ASC")
    fun pagingByRecent(type: String): PagingSource<Int, LibraryItemEntity>

    @Query("SELECT * FROM library_items WHERE type = :type ORDER BY name COLLATE NOCASE ASC")
    fun pagingByName(type: String): PagingSource<Int, LibraryItemEntity>

    @Query("SELECT * FROM library_items WHERE type = :type ORDER BY creator COLLATE NOCASE ASC, name COLLATE NOCASE ASC")
    fun pagingByCreator(type: String): PagingSource<Int, LibraryItemEntity>

    @Upsert
    suspend fun upsertAll(items: List<LibraryItemEntity>)

    @Query("SELECT COALESCE(MAX(position), -1) FROM library_items WHERE type = :type")
    suspend fun maxPosition(type: String): Int

    @Query("SELECT COALESCE(MIN(position), 0) FROM library_items WHERE type = :type")
    suspend fun minPosition(type: String): Int

    @Query("DELETE FROM library_items WHERE type = :type")
    suspend fun clearType(type: String)

    @Query("DELETE FROM library_items WHERE type = :type AND id = :id")
    suspend fun delete(type: String, id: String)

    @Query("UPDATE library_items SET name = :name WHERE type = :type AND id = :id")
    suspend fun rename(type: String, id: String, name: String)

    @Query("SELECT * FROM library_items WHERE type = :type ORDER BY position ASC")
    suspend fun all(type: String): List<LibraryItemEntity>
}

@Dao
interface LibraryRemoteKeyDao {
    @Query("SELECT * FROM library_remote_keys WHERE type = :type")
    suspend fun get(type: String): LibraryRemoteKeyEntity?

    @Upsert
    suspend fun upsert(key: LibraryRemoteKeyEntity)

    @Query("DELETE FROM library_remote_keys WHERE type = :type")
    suspend fun delete(type: String)
}

@Dao
interface CachedResponseDao {
    @Query("SELECT * FROM cached_responses WHERE `key` = :key")
    suspend fun get(key: String): CachedResponseEntity?

    @Query("SELECT * FROM cached_responses WHERE `key` = :key")
    fun observe(key: String): Flow<CachedResponseEntity?>

    @Upsert
    suspend fun upsert(entity: CachedResponseEntity)

    @Query("DELETE FROM cached_responses WHERE `key` = :key")
    suspend fun delete(key: String)
}

@Dao
interface LyricsDao {
    @Query("SELECT * FROM lyrics_cache WHERE trackKey = :key")
    suspend fun get(key: String): LyricsEntity?

    @Upsert
    suspend fun upsert(entity: LyricsEntity)
}

@Entity(tableName = "favorite_stations")
data class FavoriteStationEntity(@PrimaryKey val id: String, val json: String, val addedAt: Long)

@Dao
interface FavoriteStationDao {
    @Query("SELECT * FROM favorite_stations ORDER BY addedAt DESC")
    fun observe(): Flow<List<FavoriteStationEntity>>

    @Upsert
    suspend fun upsert(entity: FavoriteStationEntity)

    @Query("DELETE FROM favorite_stations WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM favorite_stations")
    suspend fun clear()
}

/** A free/local song the listener liked ("Liked songs" without a Spotify account). [json] is a PlayableMedia. */
@Entity(tableName = "liked_media")
data class LikedMediaEntity(@PrimaryKey val mediaId: String, val json: String, val addedAt: Long)

@Dao
interface LikedMediaDao {
    @Query("SELECT * FROM liked_media ORDER BY addedAt DESC")
    fun observe(): Flow<List<LikedMediaEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM liked_media WHERE mediaId = :id)")
    fun observeIsLiked(id: String): Flow<Boolean>

    @Upsert
    suspend fun upsert(entity: LikedMediaEntity)

    @Query("DELETE FROM liked_media WHERE mediaId = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM liked_media")
    suspend fun clear()
}

/** "Jump back in" history. [json] is a RecentItem. */
@Entity(tableName = "recent_items")
data class RecentItemEntity(@PrimaryKey val key: String, val json: String, val playedAt: Long)

@Dao
interface RecentItemDao {
    @Query("SELECT * FROM recent_items ORDER BY playedAt DESC LIMIT :limit")
    fun observe(limit: Int): Flow<List<RecentItemEntity>>

    @Upsert
    suspend fun upsert(entity: RecentItemEntity)

    /** Keeps the table small. */
    @Query("DELETE FROM recent_items WHERE `key` NOT IN (SELECT `key` FROM recent_items ORDER BY playedAt DESC LIMIT :keep)")
    suspend fun trim(keep: Int)

    @Query("DELETE FROM recent_items")
    suspend fun clear()
}

/** Podcasts the listener follows. [json] is a Podcast. */
@Entity(tableName = "followed_podcasts")
data class FollowedPodcastEntity(@PrimaryKey val feedUrl: String, val json: String, val followedAt: Long)

@Dao
interface FollowedPodcastDao {
    @Query("SELECT * FROM followed_podcasts ORDER BY followedAt DESC")
    fun observe(): Flow<List<FollowedPodcastEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM followed_podcasts WHERE feedUrl = :feedUrl)")
    fun observeIsFollowed(feedUrl: String): Flow<Boolean>

    @Upsert
    suspend fun upsert(entity: FollowedPodcastEntity)

    @Query("DELETE FROM followed_podcasts WHERE feedUrl = :feedUrl")
    suspend fun delete(feedUrl: String)

    @Query("DELETE FROM followed_podcasts")
    suspend fun clear()
}

/** Per-episode playback state: position, finished flag, playback speed (per-show override). */
@Entity(tableName = "podcast_episode_states", primaryKeys = ["feedUrl", "episodeId"])
data class PodcastEpisodeStateEntity(
    val feedUrl: String,
    val episodeId: String,
    val positionMs: Long = 0,
    val isFinished: Boolean = false,
    val durationMs: Long = 0,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Per-show playback speed setting. */
@Entity(tableName = "podcast_show_speeds")
data class PodcastShowSpeedEntity(
    @PrimaryKey val feedUrl: String,
    val speed: Float = 1f,
)

@Dao
interface PodcastEpisodeStateDao {
    @Query("SELECT * FROM podcast_episode_states WHERE feedUrl = :feedUrl AND episodeId = :episodeId")
    suspend fun get(feedUrl: String, episodeId: String): PodcastEpisodeStateEntity?

    @Query("SELECT * FROM podcast_episode_states WHERE feedUrl = :feedUrl")
    fun observeAll(feedUrl: String): Flow<List<PodcastEpisodeStateEntity>>

    @Upsert
    suspend fun upsert(entity: PodcastEpisodeStateEntity)

    @Query("DELETE FROM podcast_episode_states WHERE feedUrl = :feedUrl AND episodeId = :episodeId")
    suspend fun delete(feedUrl: String, episodeId: String)
}

@Dao
interface PodcastShowSpeedDao {
    @Query("SELECT * FROM podcast_show_speeds WHERE feedUrl = :feedUrl")
    suspend fun get(feedUrl: String): PodcastShowSpeedEntity?

    @Query("SELECT * FROM podcast_show_speeds WHERE feedUrl = :feedUrl")
    fun observe(feedUrl: String): Flow<PodcastShowSpeedEntity?>

    @Query("SELECT * FROM podcast_show_speeds")
    fun observeAll(): Flow<List<PodcastShowSpeedEntity>>

    @Upsert
    suspend fun upsert(entity: PodcastShowSpeedEntity)

    @Query("DELETE FROM podcast_show_speeds WHERE feedUrl = :feedUrl")
    suspend fun delete(feedUrl: String)
}

/** Rule for auto-downloading new items from a playlist or Liked Songs. */
@Entity(tableName = "auto_download_rules")
data class AutoDownloadRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val type: String, // LibraryItemType name
    val enabled: Boolean = true,
    val lastSyncMs: Long = 0,
    val downloadFormat: String? = null, // DownloadFormat name
    val wifiOnly: Boolean = true,
)

@Dao
interface AutoDownloadRuleDao {
    @Query("SELECT * FROM auto_download_rules ORDER BY id")
    fun observeAll(): Flow<List<AutoDownloadRuleEntity>>

    @Query("SELECT * FROM auto_download_rules WHERE enabled = 1")
    suspend fun getEnabled(): List<AutoDownloadRuleEntity>

    @Upsert
    suspend fun upsert(entity: AutoDownloadRuleEntity)

    @Query("UPDATE auto_download_rules SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE auto_download_rules SET lastSyncMs = :lastSyncMs WHERE id = :id")
    suspend fun updateLastSync(id: String, lastSyncMs: Long)

    @Query("DELETE FROM auto_download_rules WHERE id = :id")
    suspend fun delete(id: String)
}


/** A playlist made by the person (or saved from Spotify, then [source] is "spotify:<id>"). */
@Entity(tableName = "user_playlists")
data class UserPlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val source: String? = null,
    /** Folder in "Your playlists", or null for the main list. */
    val folderId: String? = null,
    /** Path of the playlist's own cover picture inside app files, or null for the first song's art. */
    val coverPath: String? = null,
)

/** One song of a playlist; [json] is a serialized PlayableMedia. */
@Entity(tableName = "user_playlist_items", primaryKeys = ["playlistId", "mediaId"])
data class UserPlaylistItemEntity(
    val playlistId: String,
    val mediaId: String,
    val position: Int,
    val json: String,
    val addedAt: Long,
)

data class UserPlaylistSummaryRow(
    val id: String,
    val name: String,
    val source: String?,
    val updatedAt: Long,
    val count: Int,
    val firstJson: String?,
    val folderId: String?,
    val coverPath: String?,
)

@Dao
interface UserPlaylistDao {
    @Query(
        """SELECT p.id, p.name, p.source, p.updatedAt, p.folderId, p.coverPath,
           (SELECT COUNT(*) FROM user_playlist_items i WHERE i.playlistId = p.id) AS count,
           (SELECT i.json FROM user_playlist_items i WHERE i.playlistId = p.id ORDER BY i.position LIMIT 1) AS firstJson
           FROM user_playlists p ORDER BY p.updatedAt DESC""",
    )
    fun observeSummaries(): Flow<List<UserPlaylistSummaryRow>>

    @Query("SELECT * FROM user_playlists WHERE id = :id")
    fun observePlaylist(id: String): Flow<UserPlaylistEntity?>

    @Query("SELECT * FROM user_playlists")
    suspend fun allPlaylists(): List<UserPlaylistEntity>

    @Query("SELECT * FROM user_playlists WHERE source = :source LIMIT 1")
    suspend fun bySource(source: String): UserPlaylistEntity?

    @Query("SELECT * FROM user_playlist_items WHERE playlistId = :id ORDER BY position")
    fun observeItems(id: String): Flow<List<UserPlaylistItemEntity>>

    @Query("SELECT * FROM user_playlist_items WHERE playlistId = :id ORDER BY position")
    suspend fun items(id: String): List<UserPlaylistItemEntity>

    @Query("SELECT * FROM user_playlist_items")
    suspend fun allItems(): List<UserPlaylistItemEntity>

    @Query("SELECT COALESCE(MAX(position), -1) FROM user_playlist_items WHERE playlistId = :id")
    suspend fun lastPosition(id: String): Int

    @Upsert suspend fun upsertPlaylist(entity: UserPlaylistEntity)
    @Upsert suspend fun upsertItems(items: List<UserPlaylistItemEntity>)

    @Query("UPDATE user_playlists SET folderId = :folderId WHERE id = :id")
    suspend fun setFolder(id: String, folderId: String?)

    @Query("UPDATE user_playlists SET folderId = NULL WHERE folderId = :folderId")
    suspend fun unfolder(folderId: String)

    @Query("UPDATE user_playlists SET coverPath = :path WHERE id = :id")
    suspend fun setCover(id: String, path: String?)

    @Query("DELETE FROM playlist_folders")
    suspend fun clearFolders()

    @Query("UPDATE user_playlists SET name = :name, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: String, name: String, now: Long)

    @Query("UPDATE user_playlists SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: String, now: Long)

    @Query("DELETE FROM user_playlists WHERE id = :id")
    suspend fun deletePlaylist(id: String)

    @Query("DELETE FROM user_playlist_items WHERE playlistId = :id")
    suspend fun clearItems(id: String)

    @Query("DELETE FROM user_playlist_items WHERE playlistId = :id AND mediaId = :mediaId")
    suspend fun removeItem(id: String, mediaId: String)

    @Query("DELETE FROM user_playlist_items")
    suspend fun clearAllItems()

    @Query("DELETE FROM user_playlists")
    suspend fun clearPlaylists()
}


/** One listen: a song played for at least half a minute. [json] is a serialized PlayableMedia. */
@Entity(tableName = "play_log", indices = [androidx.room.Index("playedAt"), androidx.room.Index("mediaId")])
data class PlayLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: String,
    val artist: String,
    val json: String,
    val playedAt: Long,
    val listenedMs: Long,
)

data class PlayCountRow(val mediaId: String, val json: String, val plays: Int, val listenedMs: Long, val lastPlayed: Long)
data class ArtistCountRow(val artist: String, val plays: Int, val listenedMs: Long, val json: String)

/** One listen, without the song itself: enough for the listening map and year by year. */
data class PlayRowLite(val playedAt: Long, val listenedMs: Long, val mediaId: String, val artist: String)

@Dao
interface PlayLogDao {
    @androidx.room.Insert suspend fun insert(entity: PlayLogEntity)

    @Query(
        """SELECT mediaId, json, COUNT(*) AS plays, SUM(listenedMs) AS listenedMs, MAX(playedAt) AS lastPlayed
           FROM play_log WHERE playedAt >= :since GROUP BY mediaId ORDER BY plays DESC, listenedMs DESC LIMIT :limit""",
    )
    suspend fun topSongs(since: Long, limit: Int): List<PlayCountRow>

    @Query(
        """SELECT artist, COUNT(*) AS plays, SUM(listenedMs) AS listenedMs, MAX(json) AS json
           FROM play_log WHERE playedAt >= :since AND artist != '' GROUP BY artist ORDER BY plays DESC LIMIT :limit""",
    )
    suspend fun topArtists(since: Long, limit: Int): List<ArtistCountRow>

    @Query("SELECT COALESCE(SUM(listenedMs), 0) FROM play_log WHERE playedAt >= :since")
    suspend fun listenedSince(since: Long): Long

    @Query("SELECT COUNT(DISTINCT mediaId) FROM play_log WHERE playedAt >= :since")
    suspend fun distinctSongsSince(since: Long): Int

    /** Songs played at least [minPlays] times before [before] but not since then. */
    @Query(
        """SELECT mediaId, json, COUNT(*) AS plays, SUM(listenedMs) AS listenedMs, MAX(playedAt) AS lastPlayed
           FROM play_log GROUP BY mediaId HAVING MAX(playedAt) < :before AND COUNT(*) >= :minPlays
           ORDER BY plays DESC LIMIT :limit""",
    )
    suspend fun forgotten(before: Long, minPlays: Int, limit: Int): List<PlayCountRow>

    @Query("SELECT * FROM play_log")
    suspend fun all(): List<PlayLogEntity>

    @Query("SELECT playedAt, listenedMs, mediaId, artist FROM play_log WHERE playedAt >= :since ORDER BY playedAt")
    suspend fun playsSince(since: Long): List<PlayRowLite>

    /** Every logged listen inside [start, end), in the order it played (the daily timeline). */
    @Query("SELECT * FROM play_log WHERE playedAt >= :start AND playedAt < :end ORDER BY playedAt ASC")
    suspend fun entriesBetween(start: Long, end: Long): List<PlayLogEntity>

    /** All distinct mediaIds that have been played (for "Never Played" smart playlist) */
    @Query("SELECT DISTINCT mediaId FROM play_log")
    suspend fun allPlayedMediaIds(): List<String>

    @androidx.room.Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun insertAll(entities: List<PlayLogEntity>)

    @Query("DELETE FROM play_log")
    suspend fun clear()
}

/** A folder for "Your playlists". Deleting one puts its playlists back in the main list. */
@Entity(tableName = "playlist_folders")
data class PlaylistFolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val position: Int,
    val createdAt: Long,
)

@Dao
interface PlaylistFolderDao {
    @Query("SELECT * FROM playlist_folders ORDER BY position, name COLLATE NOCASE")
    fun observeAll(): Flow<List<PlaylistFolderEntity>>

    @Query("SELECT * FROM playlist_folders ORDER BY position, name COLLATE NOCASE")
    suspend fun all(): List<PlaylistFolderEntity>

    @Query("SELECT MAX(position) FROM playlist_folders")
    suspend fun lastPosition(): Int?

    @Upsert suspend fun upsert(entity: PlaylistFolderEntity)

    @Query("UPDATE playlist_folders SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("DELETE FROM playlist_folders WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM playlist_folders")
    suspend fun clear()
}

/** Searchable lyrics of one saved song; [text] is lower-case, lines joined by '\n'. */
@Entity(tableName = "lyrics_index")
data class LyricsIndexEntity(
    @PrimaryKey val mediaId: String,
    val title: String,
    val artist: String,
    val json: String,
    val text: String,
    /** False = lyrics not found (do not retry for 30 days). */
    val found: Boolean,
    val updatedAt: Long,
)

@Dao
interface LyricsIndexDao {
    @Query("SELECT * FROM lyrics_index")
    suspend fun all(): List<LyricsIndexEntity>

    @Upsert suspend fun upsertAll(rows: List<LyricsIndexEntity>)

    @Query("DELETE FROM lyrics_index WHERE mediaId = :mediaId")
    suspend fun delete(mediaId: String)

    @Query("DELETE FROM lyrics_index")
    suspend fun clear()

    @Query("SELECT * FROM lyrics_index WHERE text LIKE '%' || :q || '%' ESCAPE '\\' ORDER BY title COLLATE NOCASE")
    fun search(q: String): Flow<List<LyricsIndexEntity>>
}

@Database(
    entities = [
        RecentSearchEntity::class,
        LibraryItemEntity::class,
        LibraryRemoteKeyEntity::class,
        CachedResponseEntity::class,
        LyricsEntity::class,
        FavoriteStationEntity::class,
        LikedMediaEntity::class,
        RecentItemEntity::class,
        FollowedPodcastEntity::class,
        PodcastEpisodeStateEntity::class,
        PodcastShowSpeedEntity::class,
        AutoDownloadRuleEntity::class,
        UserPlaylistEntity::class,
        UserPlaylistItemEntity::class,
        PlayLogEntity::class,
        PlaylistFolderEntity::class,
        LyricsIndexEntity::class,
    ],
    version = 7,
    exportSchema = true,
    // This database holds real user data - Liked Songs, their own playlists, history, followed
    // podcasts, saved stations - so every version bump needs a migration. Without one Room falls
    // back to wiping the file and the user loses the lot.
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
    ],
)
abstract class SpotineilDatabase : RoomDatabase() {
    abstract fun recentSearchDao(): RecentSearchDao
    abstract fun libraryDao(): LibraryDao
    abstract fun libraryRemoteKeyDao(): LibraryRemoteKeyDao
    abstract fun cachedResponseDao(): CachedResponseDao
    abstract fun podcastEpisodeStateDao(): PodcastEpisodeStateDao
    abstract fun podcastShowSpeedDao(): PodcastShowSpeedDao
    abstract fun autoDownloadRuleDao(): AutoDownloadRuleDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun favoriteStationDao(): FavoriteStationDao
    abstract fun likedMediaDao(): LikedMediaDao
    abstract fun recentItemDao(): RecentItemDao
    abstract fun followedPodcastDao(): FollowedPodcastDao
    abstract fun userPlaylistDao(): UserPlaylistDao
    abstract fun playLogDao(): PlayLogDao
    abstract fun playlistFolderDao(): PlaylistFolderDao
    abstract fun lyricsIndexDao(): LyricsIndexDao
}
