package com.spotineil.core.data.repository

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.spotineil.core.common.AppDispatcher
import com.spotineil.core.common.Dispatcher
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.spotineil.core.model.LocalTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

/** Audio files on the device (MediaStore). Requires READ_MEDIA_AUDIO / READ_EXTERNAL_STORAGE. */
interface LocalMediaRepository {
    suspend fun tracks(): List<LocalTrack>

    /** Songs Spotineil downloaded (Music/Spotineil, and [folder] when one was picked, e.g. "Music/Mine/"). */
    suspend fun downloads(folder: String? = null): List<LocalTrack> =
        if (folder.isNullOrBlank()) {
            tracks(DOWNLOADS_SELECTION, arrayOf("%Music/Spotineil%"))
        } else {
            tracks("$DOWNLOADS_SELECTION OR $DOWNLOADS_SELECTION", arrayOf("%Music/Spotineil%", folder.trimEnd('/') + "/%"))
        }

    suspend fun tracks(selection: String, args: Array<String>): List<LocalTrack> = emptyList()

    /**
     * The same files, paged: one MediaStore query window at a time, so a phone with thousands
     * of songs doesn't hold them all in memory just to scroll the list. [downloadsOnly]
     * narrows to what Spotineil saved (in [folder] too, when one was picked).
     */
    fun tracksPaging(downloadsOnly: Boolean, folder: String?): Flow<PagingData<LocalTrack>> =
        flowOf(PagingData.empty())
}

@Singleton
class MediaStoreRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(AppDispatcher.IO) private val io: CoroutineDispatcher,
) : LocalMediaRepository {

    override suspend fun tracks(): List<LocalTrack> = tracks("${MediaStore.Audio.Media.IS_MUSIC} != 0", emptyArray())

    override suspend fun tracks(selection: String, args: Array<String>): List<LocalTrack> =
        queryTracks(selection, args, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")

    override fun tracksPaging(downloadsOnly: Boolean, folder: String?): Flow<PagingData<LocalTrack>> {
        val selection: String
        val args: Array<String>
        if (downloadsOnly) {
            selection = DOWNLOADS_SELECTION
            args = arrayOf("%Music/Spotineil%")
        } else {
            selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
            args = emptyArray()
        }
        // A picked folder adds its downloads too. (A blank one is just the usual place.)
        val pagingSelection = if (downloadsOnly && !folder.isNullOrBlank()) {
            "$DOWNLOADS_SELECTION OR $DOWNLOADS_SELECTION"
        } else {
            selection
        }
        val pagingArgs = if (pagingSelection === selection) {
            args
        } else {
            arrayOf("%Music/Spotineil%", folder!!.trimEnd('/') + "/%")
        }
        return androidx.paging.Pager(
            androidx.paging.PagingConfig(pageSize = PAGE_SIZE, enablePlaceholders = false),
        ) {
            LocalTracksPagingSource(selection = pagingSelection, args = pagingArgs)
        }.flow
    }

    private inner class LocalTracksPagingSource(
        private val selection: String,
        private val args: Array<String>,
    ) : PagingSource<Int, LocalTrack>() {

        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, LocalTrack> {
            val from = params.key ?: 0
            val limit = params.loadSize.coerceAtLeast(1)
            val items = queryTracks(
                selection,
                args,
                "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC",
                limit = limit,
                offset = from,
            )
            return LoadResult.Page(
                data = items,
                prevKey = if (from == 0) null else (from - items.size).coerceAtLeast(0),
                nextKey = if (items.size < limit) null else from + items.size,
            )
        }

        override fun getRefreshKey(state: PagingState<Int, LocalTrack>): Int? = null
    }

    private suspend fun queryTracks(
        selection: String,
        args: Array<String>,
        sortOrder: String,
        limit: Int? = null,
        offset: Int = 0,
    ): List<LocalTrack> = withContext(io) {
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
        )
        val result = mutableListOf<LocalTrack>()
        runCatching {
            // LIMIT/OFFSET go in query arguments: since Android 11 MediaStore rejects them inside
            // the sort order ("Invalid token LIMIT"), which would leave the list empty.
            val queryArgs = android.os.Bundle().apply {
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                if (args.isNotEmpty()) putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sortOrder)
                if (limit != null) {
                    putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, limit)
                    putInt(android.content.ContentResolver.QUERY_ARG_OFFSET, offset)
                }
            }
            context.contentResolver.query(collection, projection, queryArgs, null)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    val albumArt = ContentUris.withAppendedId(ALBUM_ART_URI, c.getLong(albumIdCol))
                    result += LocalTrack(
                        id = id,
                        contentUri = ContentUris.withAppendedId(collection, id).toString(),
                        title = c.getString(titleCol) ?: "Unknown",
                        artist = c.getString(artistCol)?.takeUnless { it == MediaStore.UNKNOWN_STRING } ?: "Unknown artist",
                        album = c.getString(albumCol) ?: "",
                        durationMs = c.getLong(durCol),
                        albumArtUri = albumArt.toString(),
                        sizeBytes = c.getLong(sizeCol),
                    )
                }
            }
        }
        result
    }

    private companion object {
        val ALBUM_ART_URI: android.net.Uri = android.net.Uri.parse("content://media/external/audio/albumart")
        const val PAGE_SIZE = 50
    }
}

/** MediaStore filter for files in Music/Spotineil (where downloads are saved). */
private val DOWNLOADS_SELECTION = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
