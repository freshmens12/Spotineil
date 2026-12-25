package com.spotineil.core.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.spotineil.core.data.db.PlaylistFolderDao
import com.spotineil.core.data.db.PlaylistFolderEntity
import com.spotineil.core.data.db.UserPlaylistDao
import com.spotineil.core.data.db.UserPlaylistEntity
import com.spotineil.core.data.db.UserPlaylistItemEntity
import com.spotineil.core.model.PlayableMedia
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** A playlist in "Your playlists". */
data class UserPlaylist(
    val id: String,
    val name: String,
    val songCount: Int,
    val coverUrl: String?,
    /** "spotify:<id>" when it was saved from a Spotify playlist. */
    val source: String?,
    /** Folder it sits in, or null for the main list. */
    val folderId: String? = null,
    /** File path of the person's own cover picture inside app files, or null for [coverUrl]. */
    val coverPath: String? = null,
)

/** A folder that groups playlists in "Your playlists". */
data class PlaylistFolder(val id: String, val name: String, val position: Int)

/** The image model to show for a playlist: its own cover file when set, else the first song's art. */
fun playlistCoverModel(playlist: UserPlaylist): String? =
    playlist.coverPath?.let { File(it).toURI().toString() } ?: playlist.coverUrl

/** Read-only view of the phone's own playlists, small enough to fake in unit tests. */
interface UserPlaylistSource {
    val playlists: Flow<List<UserPlaylist>>
    fun songs(id: String): Flow<List<PlayableMedia>>
}

/** Playlists made on this phone: create, rename, delete, add/remove/reorder songs. Stored in Room. */
@Singleton
class UserPlaylistRepository @Inject constructor(
    private val dao: UserPlaylistDao,
    private val folderDao: PlaylistFolderDao,
    private val json: Json,
    @ApplicationContext private val context: Context,
) : UserPlaylistSource {
    override val playlists: Flow<List<UserPlaylist>> = dao.observeSummaries().map { rows ->
        rows.map { r ->
            UserPlaylist(r.id, r.name, r.count, r.firstJson?.let(::decode)?.artworkUrl, r.source, r.folderId, r.coverPath)
        }
    }

    /** Playlist folders, in the order the person made them. */
    val folders: Flow<List<PlaylistFolder>> = folderDao.observeAll().map { rows ->
        rows.map { PlaylistFolder(it.id, it.name, it.position) }
    }

    fun playlist(id: String): Flow<UserPlaylist?> = dao.observePlaylist(id).map { p ->
        p?.let { UserPlaylist(it.id, it.name, 0, null, it.source, it.folderId, it.coverPath) }
    }

    override fun songs(id: String): Flow<List<PlayableMedia>> = dao.observeItems(id).map { rows -> rows.mapNotNull { decode(it.json) } }

    /** The songs in their current order (for export). */
    suspend fun currentSongs(id: String): List<PlayableMedia> = dao.items(id).mapNotNull { decode(it.json) }

    suspend fun nameOf(id: String): String? = dao.observePlaylist(id).first()?.name

    suspend fun create(name: String, songs: List<PlayableMedia> = emptyList(), source: String? = null): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        dao.upsertPlaylist(UserPlaylistEntity(id, name.trim().ifEmpty { "My playlist" }, now, now, source))
        if (songs.isNotEmpty()) replaceSongs(id, songs)
        return id
    }

    /** The playlist saved earlier from [source] (e.g. a Spotify playlist), if any. */
    suspend fun findBySource(source: String): String? = dao.bySource(source)?.id

    suspend fun rename(id: String, name: String) = dao.rename(id, name.trim().ifEmpty { "My playlist" }, System.currentTimeMillis())

    suspend fun delete(id: String) {
        deleteCoverFile(id)
        dao.clearItems(id)
        dao.deletePlaylist(id)
    }

    /** Makes a folder at the end of the folder list and returns its id. */
    suspend fun createFolder(name: String): String {
        val id = UUID.randomUUID().toString()
        val position = (folderDao.lastPosition() ?: -1) + 1
        folderDao.upsert(PlaylistFolderEntity(id, name.trim().ifEmpty { "New folder" }, position, System.currentTimeMillis()))
        return id
    }

    suspend fun renameFolder(id: String, name: String) =
        folderDao.rename(id, name.trim().ifEmpty { "New folder" })

    /** Deletes a folder; its playlists stay and move back to the main list. */
    suspend fun deleteFolder(id: String) {
        dao.unfolder(id)
        folderDao.delete(id)
    }

    /** Puts a playlist in [folderId], or back in the main list when null. */
    suspend fun moveToFolder(playlistId: String, folderId: String?) = dao.setFolder(playlistId, folderId)

    /**
     * Copies the picture at [source] into app files as this playlist's cover (at most 512 px,
     * JPEG). Returns false when the picture cannot be read; the old cover is kept then.
     */
    suspend fun setCover(id: String, source: Uri): Boolean = withContext(Dispatchers.IO) {
        val bitmap = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(source)?.use { BitmapFactory.decodeStream(it, null, options) }
        }.getOrNull() ?: return@withContext false
        if (bitmap.width <= 0 || bitmap.height <= 0) return@withContext false
        val longSide = maxOf(bitmap.width, bitmap.height)
        val scaled = if (longSide > 512) {
            val ratio = 512f / longSide
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
                (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
                true,
            )
        } else {
            bitmap
        }
        runCatching {
            val dir = File(context.filesDir, COVERS_DIR).also { it.mkdirs() }
            val file = File(dir, "$id.jpg")
            FileOutputStream(file).use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, 88, out) }
            dao.setCover(id, file.absolutePath)
        }.isSuccess
    }

    /** Removes the playlist's own cover; the first song's artwork shows again. */
    suspend fun clearCover(id: String) {
        deleteCoverFile(id)
        dao.setCover(id, null)
    }

    private fun deleteCoverFile(id: String) {
        runCatching { File(File(context.filesDir, COVERS_DIR), "$id.jpg").delete() }
    }

    /** Adds [songs] at the end; songs already in the playlist are skipped. Returns how many were added. */
    suspend fun add(id: String, songs: List<PlayableMedia>): Int {
        val existing = dao.items(id).mapTo(HashSet()) { it.mediaId }
        var pos = dao.lastPosition(id)
        val now = System.currentTimeMillis()
        val fresh = songs.distinctBy { it.mediaId }.filter { it.mediaId !in existing }
            .map { UserPlaylistItemEntity(id, it.mediaId, ++pos, encode(it), now) }
        if (fresh.isNotEmpty()) {
            dao.upsertItems(fresh)
            dao.touch(id, now)
        }
        return fresh.size
    }

    suspend fun remove(id: String, mediaId: String) {
        dao.removeItem(id, mediaId)
        dao.touch(id, System.currentTimeMillis())
    }

    /** The playlist's rows exactly as stored (cleanup snapshots for undo). */
    suspend fun snapshotItems(id: String): List<UserPlaylistItemEntity> = dao.items(id)

    /** Puts a [snapshotItems] snapshot back whole (cleanup undo). */
    suspend fun restoreItems(id: String, items: List<UserPlaylistItemEntity>) {
        dao.clearItems(id)
        dao.upsertItems(items)
        dao.touch(id, System.currentTimeMillis())
    }

    /** Moves the song at [from] to [to] (indices in the playlist's order). */
    suspend fun move(id: String, from: Int, to: Int) {
        val items = dao.items(id).toMutableList()
        if (from !in items.indices || to !in items.indices || from == to) return
        items.add(to, items.removeAt(from))
        dao.upsertItems(items.mapIndexed { i, it -> it.copy(position = i) })
    }

    /** Replaces all songs (used when a Spotify playlist is saved again). */
    suspend fun replaceSongs(id: String, songs: List<PlayableMedia>) {
        val now = System.currentTimeMillis()
        dao.clearItems(id)
        dao.upsertItems(songs.distinctBy { it.mediaId }.mapIndexed { i, m -> UserPlaylistItemEntity(id, m.mediaId, i, encode(m), now) })
        dao.touch(id, now)
    }

    private fun encode(m: PlayableMedia) = json.encodeToString(PlayableMedia.serializer(), m)
    private fun decode(s: String): PlayableMedia? = runCatching { json.decodeFromString(PlayableMedia.serializer(), s) }.getOrNull()

    private companion object {
        const val COVERS_DIR = "playlist_covers"
    }
}
