package com.spotineil.core.player.youtube

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.model.DownloadStatus
import com.spotineil.core.model.SavedVideo
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * The music videos Spotineil saved on this phone. They can be deleted from the list, so it only ever
 * holds the app's own: everything in Movies/Spotineil, but in a folder the person picked (which can
 * hold their own videos) only the files named the way Spotineil names them.
 */
@Singleton
class SavedVideos @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val downloader: YouTubeDownloader,
) {
    /** Newest first. Needs no permission: the app may always see what it saved itself. */
    suspend fun list(): List<SavedVideo> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, SavedVideo>()
        fun add(video: SavedVideo) { found.putIfAbsent(video.uri, video) }

        runCatching { inMovies().forEach(::add) }
        settings.settings.first().downloads.video.folderUri?.let { folder ->
            runCatching { inFolder(Uri.parse(folder)).forEach(::add) }
        }
        // Still on the download list, but somewhere else (a folder that was picked before).
        val done = downloader.tasks.value.filter { it.video != null && it.status == DownloadStatus.Done && it.fileUri != null }
        done.forEach { task ->
            val uri = task.fileUri!!
            if (uri !in found) runCatching { file(Uri.parse(uri), task.addedAt) }.getOrNull()?.let(::add)
        }
        val artwork = done.associate { it.fileUri to it.artworkUrl }
        found.values.map { it.copy(artworkUrl = artwork[it.uri]) }.sortedByDescending { it.savedAt }
    }

    private fun inMovies(): List<SavedVideo> {
        // The same kind of link a download keeps, so both are recognised as one file.
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val columns = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
        )
        val result = mutableListOf<SavedVideo>()
        context.contentResolver.query(
            collection, columns, "${MediaStore.Video.Media.RELATIVE_PATH} = ?", arrayOf(YouTubeDownloader.VIDEO_FOLDER + "/"), null,
        )?.use { c ->
            while (c.moveToNext()) {
                result += SavedVideo(
                    uri = ContentUris.withAppendedId(collection, c.getLong(0)).toString(),
                    name = c.getString(1) ?: continue,
                    sizeBytes = c.getLong(2),
                    savedAt = c.getLong(3) * 1000,
                )
            }
        }
        return result
    }

    private fun inFolder(tree: Uri): List<SavedVideo> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val result = mutableListOf<SavedVideo>()
        context.contentResolver.query(children, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val video = SavedVideo(
                    uri = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)).toString(),
                    name = c.getString(1) ?: continue,
                    sizeBytes = c.getLong(2),
                    savedAt = c.getLong(3),
                )
                if (video.isOurs) result += video
            }
        }
        return result
    }

    /** One file, or null when it is gone or can't be read any more. */
    private fun file(uri: Uri, savedAt: Long): SavedVideo? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) SavedVideo(uri.toString(), c.getString(0) ?: return null, c.getLong(1), savedAt) else null
        }

    /** Deletes [video] from the phone (and from the download list). False when Android doesn't allow it. */
    suspend fun delete(video: SavedVideo): Boolean = withContext(Dispatchers.IO) {
        val uri = Uri.parse(video.uri)
        val gone = try {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                DocumentsContract.deleteDocument(context.contentResolver, uri)
            } else {
                context.contentResolver.delete(uri, null, null) > 0
            }
        } catch (_: Exception) {
            false
        }
        // It may have failed only because the file wasn't there any more.
        val deleted = gone || !exists(uri)
        if (deleted) downloader.forgetVideo(video.uri)
        deleted
    }

    private fun exists(uri: Uri): Boolean = try {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
    } catch (_: java.io.FileNotFoundException) {
        false
    } catch (_: Exception) {
        true // no access any more, but it may well be there
    }
}
