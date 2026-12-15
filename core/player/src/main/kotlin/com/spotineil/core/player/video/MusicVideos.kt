package com.spotineil.core.player.video

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Process
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import com.spotineil.core.data.cache.JsonCache
import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.data.innertube.ResolvedYouTubeVideo
import com.spotineil.core.data.innertube.StreamPiece
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.model.MusicVideo
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.VideoTimeline
import com.spotineil.core.player.youtube.AudioConvert
import com.spotineil.core.player.youtube.YouTubeDownloader
import com.spotineil.core.player.youtube.YouTubeStreamDataSourceFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** A music video that is ready to follow its song. */
class ReadyMusicVideo(
    val video: MusicVideo,
    val stream: ResolvedYouTubeVideo,
    /** At first it can be only sure for the part now playing; it is replaced once all of it is known. */
    @Volatile var timeline: VideoTimeline,
)

/** Finds a song's music video and works out how their times line up. */
@Singleton
class MusicVideos @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalog: InnerTubeCatalogRepository,
    private val streams: YouTubeStreamDataSourceFactory,
    private val cache: JsonCache,
    private val settings: SettingsRepository,
) {
    /** Comparing soundtracks is heavy: one song at a time. */
    private val comparing = Mutex()

    /** Two threads (a song and its video) that only get what other work leaves over. */
    private val quiet = Executors.newFixedThreadPool(2) { work ->
        Thread({
            // One step above "background": that group can get almost no time on a busy phone.
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE)
            work.run()
        }, "music video match")
    }.asCoroutineDispatcher()

    /** Wraps the answer so "they don't match" (null) is remembered too. */
    @Serializable
    private data class Saved(val timeline: VideoTimeline?)

    /** The song can have a music video (it is a song from YouTube Music, not radio or a podcast). */
    fun canHaveVideo(media: PlayableMedia): Boolean =
        !media.isLive && !media.isEpisode && !media.isPreview && YouTubeDownloader.videoId(media) != null

    /** The song's official music video, or null when there is none. Throws when it can't be looked up. */
    suspend fun find(media: PlayableMedia): MusicVideo? =
        if (!canHaveVideo(media)) null else catalog.musicVideo(media.title, media.artist, media.durationMs).getOrThrow()

    // ---------------------------------------------------------------------------- streams

    private class Opened(val stream: ResolvedYouTubeVideo, val at: Long)

    private val opened = java.util.concurrent.ConcurrentHashMap<String, Opened>()

    /**
     * A video's streams. Looked up once, then kept for a few minutes. A failed lookup (or a
     * [forceRefresh] after one: expired URLs are a common mid-song failure) is retried once with
     * a completely fresh resolve before the failure is handed on — one transient hiccup must not
     * be what "Couldn't play the music video" means.
     */
    suspend fun stream(videoId: String, forceRefresh: Boolean = false): ResolvedYouTubeVideo {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            opened[videoId]?.let { o ->
                val expires = o.stream.expiresAtEpochMillis
                if (now - o.at < KEEP_STREAM_MS && (expires == null || expires - now > KEEP_STREAM_MS)) return o.stream
            }
        }
        return try {
            resolveFresh(videoId)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            android.util.Log.w("MWV", "stream resolve timed out for $videoId, retrying fresh", e)
            opened.remove(videoId)
            resolveFresh(videoId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("MWV", "stream resolve failed for $videoId, retrying fresh", e)
            opened.remove(videoId)
            resolveFresh(videoId)
        }
    }

    private suspend fun resolveFresh(videoId: String): ResolvedYouTubeVideo {
        val stream = catalog.resolveVideo(videoId).getOrThrow()
        if (opened.size >= MAX_STREAMS) opened.clear()
        opened[videoId] = Opened(stream, System.currentTimeMillis())
        return stream
    }

    private val bars = java.util.concurrent.ConcurrentHashMap<String, BlackBars>()

    /** What is known about a video's black bars, so it starts without them the next time. */
    fun blackBars(videoId: String): BlackBars {
        if (bars.size >= MAX_BARS) bars.clear()
        return bars.getOrPut(videoId) { BlackBars() }
    }

    /** It stopped working: look it up again next time. */
    fun forgetStream(videoId: String) {
        opened.remove(videoId)
    }

    // ------------------------------------------------------------------- being ready in advance

    private val prefs by lazy { context.getSharedPreferences("music_videos", Context.MODE_PRIVATE) }

    /** A music video was shown: from now on they can be made ready in advance. */
    fun onShown() {
        if (!prefs.getBoolean(USED, false)) prefs.edit().putBoolean(USED, true).apply()
    }

    /**
     * Whether a video may be made ready before it is asked for, which downloads the sound of both:
     * only for people who use music videos, on Wi-Fi, without Data saver.
     */
    suspend fun mayGetReady(): Boolean {
        if (!prefs.getBoolean(USED, false) || settings.settings.first().dataSaver) return false
        val network = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return network.activeNetwork != null && !network.isActiveNetworkMetered
    }

    // ------------------------------------------------------------------------- lining them up

    private fun key(songId: String, videoId: String) = "video:timeline:3:$songId:$videoId"

    /** How [video] lines up with [media], if that was already worked out. */
    suspend fun savedTimeline(media: PlayableMedia, video: MusicVideo): VideoTimeline? {
        val songId = YouTubeDownloader.videoId(media) ?: return null
        if (songId == video.id) return VideoTimeline.Same
        return cache.get(key(songId, video.id), Saved.serializer(), KEEP_MS)?.timeline
    }

    /**
     * How the whole video lines up with [media]. Null when their soundtracks don't match, so the
     * picture would be out of step. Throws when something can't be loaded.
     */
    suspend fun timeline(media: PlayableMedia, stream: ResolvedYouTubeVideo): VideoTimeline? {
        val songId = YouTubeDownloader.videoId(media) ?: return null
        if (songId == stream.videoId) return VideoTimeline.Same
        val key = key(songId, stream.videoId)
        cache.get(key, Saved.serializer(), KEEP_MS)?.let { return it.timeline }
        return comparing.withLock {
            cache.get(key, Saved.serializer(), KEEP_MS)?.let { return@withLock it.timeline }
            val timeline = compare(songId, stream)
            cache.put(key, Saved.serializer(), Saved(timeline))
            timeline
        }
    }

    /**
     * How the video lines up around [positionMs], from only about half a minute of the song: enough
     * to start showing it. Null when that isn't clear, or wouldn't be quicker than [timeline].
     */
    suspend fun quickTimeline(media: PlayableMedia, stream: ResolvedYouTubeVideo, positionMs: Long): VideoTimeline? {
        val songId = YouTubeDownloader.videoId(media) ?: return null
        if (songId == stream.videoId) return VideoTimeline.Same
        val song = stream(songId)
        if (!song.isWebm || !stream.isWebm) return null
        val start = positionMs.coerceIn(0L, (song.durationMs - QUICK_MS).coerceAtLeast(0L))
        val end = (start + QUICK_MS).coerceAtMost(song.durationMs)
        // The video can only be ahead by what it has extra (an intro), or a little behind.
        val extra = stream.durationMs - song.durationMs
        val videoStart = (start - QUICK_MARGIN_MS + minOf(0L, extra)).coerceAtLeast(0L)
        val videoEnd = (end + QUICK_MARGIN_MS + maxOf(0L, extra)).coerceAtMost(stream.durationMs)
        if ((end - start) + (videoEnd - videoStart) > (song.durationMs + stream.durationMs) * 6 / 10) return null
        val (songPart, videoPart) = coroutineScope {
            val a = async(Dispatchers.Default) { outlinePart(song, start, end) }
            val b = async(Dispatchers.Default) { outlinePart(stream, videoStart, videoEnd) }
            a.await() to b.await()
        }
        val shift = withContext(Dispatchers.Default) { SoundtrackAligner.quick(songPart.outline, videoPart.outline) { ensureActive() } }
        if (shift == null) return null
        val ms = videoPart.startMs - songPart.startMs + shift * 1000L / SoundtrackOutline.FRAMES_PER_SECOND
        return VideoTimeline(listOf(VideoTimeline.Part(0L, ms)))
    }

    private val ResolvedYouTubeVideo.isWebm: Boolean get() = audioMimeType == "audio/webm"

    private class OutlinePart(val startMs: Long, val outline: FloatArray)

    /** The outline of the sound from about [startMs] (its real start comes with it) to [endMs], read as it arrives. */
    private suspend fun outlinePart(stream: ResolvedYouTubeVideo, startMs: Long, endMs: Long): OutlinePart {
        val reader = OpusOutline()
        var first = -1L
        var last = -1L
        val webm = WebmAudio { time, data, offset, length ->
            if (first < 0) first = time
            last = time
            reader.add(data, length, offset)
        }
        // The download goes on in its own thread while the sound is read here, but only one piece
        // (10 s) ahead: otherwise it would fetch the whole song before it is told to stop.
        stream.sound(startMs).musicFirst().buffer(1).flowOn(Dispatchers.IO).transformWhile<StreamPiece, Unit> { piece ->
            webm.add(piece.bytes)
            last < endMs
        }.collect()
        if (first < 0) throw IOException("There is no sound")
        return OutlinePart(first, reader.result())
    }

    /** The outline of the whole sound, read as it arrives. */
    private suspend fun outlineWhole(stream: ResolvedYouTubeVideo): FloatArray {
        val reader = OpusOutline()
        val webm = WebmAudio { _, data, offset, length -> reader.add(data, length, offset) }
        var next = 0L
        stream.sound(0L).musicFirst().flowOn(Dispatchers.IO).collect { piece ->
            currentCoroutineContext().ensureActive()
            if (piece.offset != next) throw IOException("A part of the sound is missing")
            next += piece.bytes.size
            webm.add(piece.bytes)
        }
        if (next == 0L || (stream.audioBytes != null && next != stream.audioBytes)) throw IOException("The sound is incomplete")
        return reader.result()
    }

    private suspend fun compare(songId: String, stream: ResolvedYouTubeVideo): VideoTimeline? = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "soundtracks").apply { mkdirs() }
        // Sound files left behind if the app was closed in the middle of this, and outlines from long ago.
        val now = System.currentTimeMillis()
        dir.listFiles()?.forEach { f ->
            val keep = if (f.extension == OUTLINE) KEEP_OUTLINE_MS else KEEP_SOUND_MS
            if (now - f.lastModified() > keep) f.delete()
        }
        val (songOutline, videoOutline) = coroutineScope {
            val song = async { outlineOf(dir, "song-$songId", { stream(songId) }) { saveSong(songId, it) } }
            val video = async { outlineOf(dir, "video-${stream.videoId}", { stream }) { saveSound(stream, it) } }
            song.await() to video.await()
        }
        val timeline = withContext(quiet) {
            SoundtrackAligner.align(songOutline, videoOutline) { ensureActive() }
        }
        // The answer itself is saved from here on.
        File(dir, "song-$songId.$OUTLINE").delete()
        File(dir, "video-${stream.videoId}.$OUTLINE").delete()
        timeline
    }

    /**
     * The outline of a soundtrack: read from its [stream] as it arrives, or (when it can't be read
     * that way) from a file that [save] downloads. It is kept until the comparison is done: if the
     * song ends or is skipped first, next time carries on from here instead of starting over.
     */
    private suspend fun outlineOf(
        dir: File,
        name: String,
        stream: suspend () -> ResolvedYouTubeVideo,
        save: suspend (File) -> Unit,
    ): FloatArray {
        val saved = File(dir, "$name.$OUTLINE")
        readOutline(saved)?.let { return it }
        val arriving = try {
            coroutineScope {
                val s = stream()
                // Behind everything else: the music playing must never wait for this.
                if (s.isWebm) withContext(quiet) { outlineWhole(s) } else null
            }
        } catch (e: TimeoutCancellationException) {
            null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (arriving != null) {
            runCatching { writeOutline(saved, arriving) }
            return arriving
        }
        val sound = File(dir, "${UUID.randomUUID()}.${name.substringBefore('-')}")
        try {
            save(sound)
            val outline = withContext(quiet) { outline(sound) }
            runCatching { writeOutline(saved, outline) }
            return outline
        } finally {
            sound.delete()
        }
    }

    private fun readOutline(file: File): FloatArray? = runCatching {
        val bytes = file.readBytes()
        if (bytes.isEmpty() || bytes.size % Float.SIZE_BYTES != 0) return null
        FloatArray(bytes.size / Float.SIZE_BYTES).also { ByteBuffer.wrap(bytes).asFloatBuffer().get(it) }
    }.getOrNull()

    private fun writeOutline(file: File, outline: FloatArray) {
        val buffer = ByteBuffer.allocate(outline.size * Float.SIZE_BYTES)
        buffer.asFloatBuffer().put(outline)
        // Never leaves half a file under the real name.
        val part = File(file.path + ".part")
        part.writeBytes(buffer.array())
        if (!part.renameTo(file)) part.delete()
    }

    private suspend fun saveSound(stream: ResolvedYouTubeVideo, file: File) {
        file.outputStream().buffered().use { out ->
            var next = 0L
            stream.sound(0L).musicFirst().collect { piece ->
                if (piece.offset != next) throw IOException("A part of the sound is missing")
                out.write(piece.bytes)
                next += piece.bytes.size
            }
            if (next == 0L || (stream.audioBytes != null && next != stream.audioBytes)) throw IOException("The sound is incomplete")
        }
    }

    /** Saves the song the way downloads do, in 1 MB pieces: one long request is very slow. */
    @OptIn(UnstableApi::class)
    private suspend fun saveSong(songId: String, file: File) = coroutineScope {
        val source = streams.createDownloadSource()
        val uri = Uri.parse("ytmusic://video/$songId")
        val buffer = ByteArray(64 * 1024)
        java.io.RandomAccessFile(file, "rw").use { out ->
            var done = 0L
            var total: Long? = null
            var failures = 0
            while (total == null || done < total) {
                MusicFirst.await()
                ensureActive()
                val before = done
                var whole = false
                try {
                    source.open(DataSpec.Builder().setUri(uri).setPosition(done).setLength(PIECE_BYTES).build())
                    val size = source.totalLength
                    if (size == null) {
                        // It can't be sent in pieces: take it whole, from the start.
                        whole = true
                        if (done > 0) {
                            source.close()
                            done = 0
                            source.open(DataSpec(uri))
                        }
                        out.setLength(0)
                    } else if (total != null && size != total) {
                        throw IOException("The song changed while it was loading")
                    }
                    total = size
                    out.seek(done)
                    while (true) {
                        ensureActive()
                        val n = source.read(buffer, 0, buffer.size)
                        if (n == C.RESULT_END_OF_INPUT) break
                        out.write(buffer, 0, n)
                        done += n
                    }
                } catch (e: IOException) {
                    failures++
                    if (failures > MAX_RETRIES) throw e
                    // A stream that only comes whole has to start again.
                    if (whole) done = 0
                    delay(1_000L * failures)
                    continue
                } finally {
                    runCatching { source.close() }
                }
                if (whole) break
                if (done == before) throw IOException("The song is incomplete")
            }
            if (done == 0L) throw IOException("The song is empty")
        }
    }

    private suspend fun outline(file: File): FloatArray = coroutineScope {
        try {
            OpusOutline.read(file) { ensureActive() }?.let { return@coroutineScope it }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Android's decoder may still be able to read it.
        }
        var outline: SoundtrackOutline? = null
        try {
            AudioConvert.decode(
                file,
                checkCancelled = { ensureActive() },
                onFormat = { f -> if (outline == null) outline = SoundtrackOutline(f.sampleRate, f.channels) },
                background = true,
                onPcm = { pcm, n -> outline?.add(pcm, n) },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IOException("The sound couldn't be read", e)
        }
        outline?.result() ?: throw IOException("There is no sound")
    }

    private companion object {
        const val KEEP_MS = 90L * 24 * 60 * 60 * 1000
        const val KEEP_STREAM_MS = 10L * 60_000
        const val MAX_STREAMS = 8
        const val MAX_BARS = 100
        const val USED = "used"
        const val QUICK_MS = 36_000L
        const val QUICK_MARGIN_MS = 6_000L
        const val KEEP_SOUND_MS = 60L * 60_000
        const val KEEP_OUTLINE_MS = 7L * 24 * 60 * 60_000
        const val OUTLINE = "outline"
        const val PIECE_BYTES = 1L shl 20
        const val MAX_RETRIES = 3
    }
}
