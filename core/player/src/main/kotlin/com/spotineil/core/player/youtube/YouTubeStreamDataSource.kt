package com.spotineil.core.player.youtube

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.LinkedBlockingQueue
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.data.innertube.ResolvedYouTubeStream
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.model.AudioStreamQuality

@Singleton
class YouTubeStreamDataSourceFactory @Inject constructor(
    private val catalog: InnerTubeCatalogRepository,
    settings: SettingsRepository,
) : DataSource.Factory {
    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The listener's chosen stream quality, for streaming only (downloads stay High). */
    private val quality = settings.settings.map { it.audio.streamQuality }
        .stateIn(prefetchScope, SharingStarted.Eagerly, AudioStreamQuality.High)

    override fun createDataSource(): DataSource = YouTubeStreamDataSource(catalog, quality = quality.value)

    /**
     * For saving a song: uses YouTube's direct audio link when there is one (it downloads at full
     * speed; the SABR stream only runs a little ahead of playback).
     */
    internal fun createDownloadSource(): YouTubeStreamDataSource = YouTubeStreamDataSource(catalog, preferDirect = true)

    private val prefetching = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /**
     * Looks up a song's stream ahead of time (the next song, just before a crossfade), so it starts
     * without waiting for YouTube when the player gets to it.
     */
    fun prefetch(uri: Uri?) {
        if (uri?.scheme != "ytmusic") return
        val videoId = uri.pathSegments.lastOrNull() ?: return
        val chosen = quality.value
        if (ResolvedStreamCache.get(videoId, quality = chosen) != null || !prefetching.add(videoId)) return
        prefetchScope.launch {
            try {
                catalog.resolveStream(videoId, chosen).onSuccess { ResolvedStreamCache.put(it, quality = chosen) }
            } finally {
                prefetching.remove(videoId)
            }
        }
    }
}

/**
 * Streams looked up in the last few minutes. Opening the same song again (a seek, the crossfade's
 * second player) or a song looked up ahead then skips the network round trip. A link that has
 * stopped working is looked up again by the data source, which also replaces it here.
 */
internal object ResolvedStreamCache {
    private const val MAX_AGE_MS = 15 * 60_000L
    private const val EXPIRY_MARGIN_MS = 2 * 60_000L
    private const val MAX_ENTRIES = 24

    private class Entry(val stream: ResolvedYouTubeStream, val at: Long)

    private val entries = java.util.concurrent.ConcurrentHashMap<String, Entry>()

    private fun key(videoId: String, quality: AudioStreamQuality): String = "${quality.name}:$videoId"

    fun get(
        videoId: String,
        now: Long = System.currentTimeMillis(),
        quality: AudioStreamQuality = AudioStreamQuality.High,
    ): ResolvedYouTubeStream? {
        val key = key(videoId, quality)
        val entry = entries[key] ?: return null
        val expires = entry.stream.expiresAtEpochMillis
        if (now - entry.at > MAX_AGE_MS || (expires != null && expires - now < EXPIRY_MARGIN_MS)) {
            entries.remove(key, entry)
            return null
        }
        return entry.stream
    }

    fun put(
        stream: ResolvedYouTubeStream,
        now: Long = System.currentTimeMillis(),
        quality: AudioStreamQuality = AudioStreamQuality.High,
    ) {
        if (entries.size >= MAX_ENTRIES) entries.clear()
        entries[key(stream.videoId, quality)] = Entry(stream, now)
    }

    fun clear() = entries.clear()
}

internal class YouTubeStreamDataSource(
    private val catalog: InnerTubeCatalogRepository,
    private val preferDirect: Boolean = false,
    private val quality: AudioStreamQuality = AudioStreamQuality.High,
) : BaseDataSource(/* isNetwork = */ true) {
    private var streamPosition = 0L
    private var remaining = C.LENGTH_UNSET.toLong()
    private var directConnection: HttpURLConnection? = null
    private var directInput: java.io.InputStream? = null
    private var sabrQueue: LinkedBlockingQueue<SabrPacket>? = null
    private var sabrBuffer: ByteArray? = null
    private var sabrOffset = 0
    private var sabrScope: CoroutineScope? = null
    private var retried = false
    private var openedUri: Uri? = null
    private var openedDataSpec: DataSpec? = null

    /** The transfer was reported as started, so its end must be reported too (once). */
    private var transferring = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        totalLength = null
        openedUri = dataSpec.uri
        openedDataSpec = dataSpec
        val videoId = dataSpec.uri.pathSegments.lastOrNull()
            ?: throw IOException("Missing YouTube video id")
        // A download opens the stream piece by piece: look it up once.
        val resolved = lastResolved?.takeIf { preferDirect && it.videoId == videoId }
            ?: ResolvedStreamCache.get(videoId, quality = quality)
            ?: resolve(videoId)
        streamPosition = dataSpec.position
        retried = false

        val sabrBytes = if (preferDirect && resolved.directUrl != null) null else resolved.sabrBytes(dataSpec.position)
        if (sabrBytes != null) {
            val queue = LinkedBlockingQueue<SabrPacket>(8)
            sabrQueue = queue
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            sabrScope = scope
            scope.launch {
                try {
                    sabrBytes.collect { bytes ->
                        if (bytes.isNotEmpty()) queue.put(SabrPacket.Bytes(bytes))
                    }
                    queue.put(SabrPacket.End)
                } catch (t: Throwable) {
                    if (t !is CancellationException) queue.put(SabrPacket.Error(t))
                    else queue.put(SabrPacket.End)
                }
            }
            remaining = if (dataSpec.length >= 0) dataSpec.length else
                resolved.contentLengthBytes?.takeIf { it > 0 }?.let { it - dataSpec.position }?.coerceAtLeast(0)
                    ?: C.LENGTH_UNSET.toLong()
            transferring = true
            transferStarted(dataSpec)
            return remaining
        }

        val directUrl = resolved.directUrl ?: throw IOException("No playable audio URL")
        remaining = openDirect(directUrl, resolved.headers, dataSpec)
        transferring = true
        transferStarted(dataSpec)
        return remaining
    }

    /** Looks the stream up on YouTube (always fresh: also used when a link stopped working). */
    private fun resolve(videoId: String): ResolvedYouTubeStream =
        kotlinx.coroutines.runBlocking {
            catalog.resolveStream(videoId, quality).getOrElse { throw IOException("Stream resolution failed", it) }
        }.also {
            lastResolved = it
            ResolvedStreamCache.put(it, quality = quality)
        }

    private var lastResolved: ResolvedYouTubeStream? = null

    /** The whole stream's size in bytes, when the last direct response said it (downloads only). */
    var totalLength: Long? = null
        private set

    private fun openDirect(url: String, headers: Map<String, String>, dataSpec: DataSpec): Long {
        var attemptedUrl = url
        repeat(2) { attempt ->
            try {
                val connection = (URL(attemptedUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    headers.forEach { (name, value) -> setRequestProperty(name, value) }
                    if (preferDirect && dataSpec.length != C.LENGTH_UNSET.toLong()) {
                        // Downloads ask for one piece at a time: YouTube slows down long requests.
                        setRequestProperty("Range", "bytes=${dataSpec.position}-${dataSpec.position + dataSpec.length - 1}")
                    } else if (dataSpec.position > 0) {
                        setRequestProperty("Range", "bytes=${dataSpec.position}-")
                    }
                }
                val code = connection.responseCode
                if (code == 403 && attempt == 0) {
                    connection.disconnect()
                    val videoId = dataSpec.uri.pathSegments.lastOrNull()
                        ?: throw IOException("Missing YouTube video id")
                    val fresh = resolve(videoId)
                    attemptedUrl = fresh.directUrl ?: throw IOException("Stream refresh returned no direct URL")
                    retried = true
                    return@repeat
                }
                if (code !in 200..299) {
                    connection.disconnect()
                    throw IOException("HTTP $code while opening audio")
                }
                val lengthHeader = connection.getHeaderField("Content-Length")?.toLongOrNull()
                directConnection = connection
                directInput = connection.inputStream
                if (preferDirect) {
                    // "bytes 0-1048575/4292623" (a piece) or just the length (the whole stream).
                    totalLength = connection.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                        ?: lengthHeader?.takeIf { code == 200 }
                    if (lengthHeader != null) return lengthHeader.also { retried = true }
                }
                val length = if (dataSpec.length >= 0) dataSpec.length else
                    if (lengthHeader != null) lengthHeader else C.LENGTH_UNSET.toLong()
                retried = true
                return length
            } catch (t: IOException) {
                if (attempt == 1) throw t
            }
        }
        throw IOException("Could not open refreshed stream")
    }

    override fun read(target: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        directInput?.let { input ->
            try {
                val read = input.read(target, offset, length)
                if (read > 0) {
                    streamPosition += read
                    bytesTransferred(read)
                }
                return read
            } catch (t: IOException) {
                if (retried) throw t
                retried = true
                val spec = openedDataSpec ?: throw t
                val videoId = spec.uri.pathSegments.lastOrNull() ?: throw t
                val fresh = resolve(videoId)
                val url = fresh.directUrl ?: throw t
                directInput?.close()
                directConnection?.disconnect()
                val refreshedSpec = spec.buildUpon().setPosition(streamPosition).build()
                openDirect(url, fresh.headers, refreshedSpec)
                return read(target, offset, length)
            }
        }

        val queue = sabrQueue ?: return C.RESULT_END_OF_INPUT
        try {
            while (true) {
                val buffer = sabrBuffer
                if (buffer != null) {
                    val count = minOf(length, buffer.size - sabrOffset)
                    if (count > 0) {
                        buffer.copyInto(target, offset, sabrOffset, sabrOffset + count)
                        sabrOffset += count
                        if (sabrOffset >= buffer.size) {
                            sabrBuffer = null
                            sabrOffset = 0
                        }
                        streamPosition += count
                        bytesTransferred(count)
                        return count
                    }
                }

                when (val packet = queue.take()) {
                    is SabrPacket.Bytes -> {
                        sabrBuffer = packet.bytes
                        sabrOffset = 0
                    }
                    SabrPacket.End -> return C.RESULT_END_OF_INPUT
                    is SabrPacket.Error -> {
                        if (!retried) {
                            retried = true
                            val spec = openedDataSpec ?: throw IOException("SABR stream failed", packet.error)
                            val videoId = spec.uri.pathSegments.lastOrNull()
                                ?: throw IOException("SABR stream failed", packet.error)
                            val fresh = resolve(videoId)
                            val freshBytes = fresh.sabrBytes(streamPosition)
                                ?: throw IOException("SABR stream refresh failed", packet.error)
                            sabrScope?.cancel()
                            val queue = LinkedBlockingQueue<SabrPacket>(8)
                            sabrQueue = queue
                            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                            sabrScope = scope
                            scope.launch {
                                try {
                                    freshBytes.collect { bytes ->
                                        if (bytes.isNotEmpty()) queue.put(SabrPacket.Bytes(bytes))
                                    }
                                    queue.put(SabrPacket.End)
                                } catch (t: Throwable) {
                                    if (t is CancellationException) queue.put(SabrPacket.End)
                                    else queue.put(SabrPacket.Error(t))
                                }
                            }
                            continue
                        }
                        throw IOException("SABR stream failed after refresh", packet.error)
                    }
                }
            }
        } catch (t: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("SABR stream interrupted", t)
        }
    }

    override fun getUri(): Uri? = openedUri

    override fun close() {
        directInput?.close()
        directConnection?.disconnect()
        sabrScope?.cancel()
        directInput = null
        directConnection = null
        sabrScope = null
        sabrQueue = null
        sabrBuffer = null
        // Also called when opening failed. Reporting the end of a transfer that never started is an
        // error of its own: it would hide the real one, and the player would skip the song instead
        // of trying again.
        if (transferring) {
            transferring = false
            transferEnded()
        }
    }

    private sealed interface SabrPacket {
        data class Bytes(val bytes: ByteArray) : SabrPacket
        data class Error(val error: Throwable) : SabrPacket
        data object End : SabrPacket
    }
}
