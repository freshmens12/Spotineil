package com.spotineil.core.data.repository

import com.spotineil.core.data.db.LikedMediaDao
import com.spotineil.core.data.db.LyricsIndexDao
import com.spotineil.core.data.db.LyricsIndexEntity
import com.spotineil.core.data.db.UserPlaylistDao
import com.spotineil.core.model.Lyrics
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.lyricsSnippet
import com.spotineil.core.model.normalizeLyricsSearch
import com.spotineil.core.model.youtubeVideoId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** One search result: the saved song and the lyric line the words were found in. */
data class IndexedLyrics(val media: PlayableMedia, val snippet: String)

/** How the lyrics index pass is going, for the status line on the search screen. */
sealed interface IndexProgress {
    data object Idle : IndexProgress
    data class Running(val checked: Int, val total: Int) : IndexProgress
    data class Done(val indexed: Int, val missing: Int) : IndexProgress
}

/**
 * On-phone lyrics search over saved songs (Liked Songs + own playlists). Each saved song's lyrics
 * are fetched once through the normal [LyricsRepository] (LRCLIB, then captions), stored lower-case
 * in `lyrics_index` and searched with SQL. Nothing leaves the phone except the same lyrics request
 * the player already makes. "Clear cache" does not touch this table.
 */
@Singleton
class LyricsSearchRepository @Inject constructor(
    private val liked: LikedMediaDao,
    private val playlists: UserPlaylistDao,
    private val index: LyricsIndexDao,
    private val lyrics: LyricsRepository,
    private val json: Json,
) {
    /** Liked Songs + every own playlist, distinct by id, podcast episodes left out. */
    suspend fun collectSavedSongs(): List<PlayableMedia> {
        val out = LinkedHashMap<String, PlayableMedia>()
        liked.observe().first().forEach { row ->
            decode(row.json)?.takeIf { !it.isEpisode }?.let { out.putIfAbsent(it.mediaId, it) }
        }
        playlists.allItems().forEach { row ->
            decode(row.json)?.takeIf { !it.isEpisode }?.let { out.putIfAbsent(it.mediaId, it) }
        }
        return out.values.toList()
    }

    /**
     * Brings the index up to date: drops songs no longer saved and looks up lyrics for up to
     * [MAX_PER_PASS] songs whose row is missing or older than 30 days (oldest first). Writes in
     * batches of 10 and reports progress. Cancellation stops cleanly after the current batch.
     */
    suspend fun refreshIndex(onProgress: (IndexProgress) -> Unit) {
        val saved = collectSavedSongs()
        val savedIds = saved.mapTo(HashSet()) { it.mediaId }
        val existing = index.all().associateBy { it.mediaId }
        existing.keys.filter { it !in savedIds }.forEach { index.delete(it) }

        val now = System.currentTimeMillis()
        val stale = saved
            .filter { m -> existing[m.mediaId]?.let { now - it.updatedAt >= RETRY_WINDOW_MS } ?: true }
            .sortedBy { existing[it.mediaId]?.updatedAt ?: 0L }
            .take(MAX_PER_PASS)

        val total = stale.size
        var checked = 0
        var indexed = 0
        var missing = 0
        onProgress(IndexProgress.Running(0, total))
        val batch = mutableListOf<LyricsIndexEntity>()
        try {
            coroutineScope {
                for (media in stale) {
                    coroutineContext.ensureActive()
                    val found = fetchLyrics(media)
                    val lines = found?.lines.orEmpty().map { it.text.trim() }.filter { it.isNotEmpty() }
                    val foundLyrics = lines.isNotEmpty()
                    val body = lines.joinToString("\n") { it.lowercase() }
                    val head = "${media.title} ${media.artist}".trim().lowercase()
                    batch += LyricsIndexEntity(
                        mediaId = media.mediaId,
                        title = media.title,
                        artist = media.artist,
                        json = json.encodeToString(PlayableMedia.serializer(), media),
                        text = if (body.isEmpty()) head else "$head\n$body",
                        found = foundLyrics,
                        updatedAt = now,
                    )
                    if (foundLyrics) indexed++ else missing++
                    checked++
                    if (batch.size >= BATCH_SIZE) {
                        index.upsertAll(batch)
                        batch.clear()
                        onProgress(IndexProgress.Running(checked, total))
                    }
                }
                if (batch.isNotEmpty()) {
                    index.upsertAll(batch)
                    batch.clear()
                }
            }
            onProgress(IndexProgress.Done(indexed, missing))
        } catch (e: CancellationException) {
            if (batch.isNotEmpty()) withContext(NonCancellable) { index.upsertAll(batch) }
            throw e
        }
    }

    /** One retry after a short wait, so one flaky network moment does not pin a song as missing. */
    private suspend fun fetchLyrics(media: PlayableMedia): Lyrics? {
        val query = LyricsQuery(
            trackName = media.title,
            artistName = media.artist,
            albumName = media.album,
            durationMs = media.durationMs,
            videoId = media.youtubeVideoId,
        )
        val first = runCatching { lyrics.lyrics(query) }
        if (first.isSuccess) return first.getOrNull()
        delay(RETRY_DELAY_MS)
        return runCatching { lyrics.lyrics(query) }.getOrNull()
    }

    /** Saved songs whose lyrics contain [query]; empty for fewer than 2 usable characters. */
    fun search(query: String): Flow<List<IndexedLyrics>> {
        val q = normalizeLyricsSearch(query)
        if (q.isEmpty()) return emptyFlow()
        val escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return index.search(escaped).map { rows ->
            rows.mapNotNull { row ->
                val media = decode(row.json) ?: return@mapNotNull null
                val snippet = lyricsSnippet(row.text, q) ?: row.text.lineSequence().firstOrNull().orEmpty()
                IndexedLyrics(media, snippet)
            }
        }
    }

    private fun decode(raw: String): PlayableMedia? =
        runCatching { json.decodeFromString(PlayableMedia.serializer(), raw) }.getOrNull()

    companion object {
        const val MAX_PER_PASS = 400
        const val BATCH_SIZE = 10
        const val RETRY_WINDOW_MS = 30L * 24 * 60 * 60 * 1000
        private const val RETRY_DELAY_MS = 1_500L
    }
}
