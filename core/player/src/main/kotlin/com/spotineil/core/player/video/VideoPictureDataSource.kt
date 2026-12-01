package com.spotineil.core.player.video

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import com.spotineil.core.data.innertube.ResolvedYouTubeVideo
import com.spotineil.core.data.innertube.StreamPiece
import com.spotineil.core.model.VideoSize
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout

/**
 * A video's picture (no sound) for ExoPlayer. ExoPlayer jumps to a byte; the stream starts at a
 * time, so the file's own index says which time that byte belongs to. Only what is watched is
 * downloaded, not everything before it.
 */
@OptIn(UnstableApi::class)
class VideoPictureDataSourceFactory(
    private val video: ResolvedYouTubeVideo,
    private val size: VideoSize,
    /** Where playing will start: the header comes together with that part. */
    private val startMs: Long,
) : DataSource.Factory {

    internal class Header(val bytes: ByteArray, val index: SegmentIndex)

    @Volatile private var header: Header? = null

    override fun createDataSource(): DataSource = VideoPictureDataSource(
        length = size.bytes,
        header = ::header,
        picture = { from -> video.picture(size, from) },
    )

    @Synchronized
    private fun header(): Header = header ?: run {
        val first = runBlocking {
            withTimeout(HEADER_TIMEOUT_MS) {
                video.picture(size, startMs.coerceIn(0L, (video.durationMs - 1).coerceAtLeast(0L))).first { it.bytes.isNotEmpty() }
            }
        }
        if (!first.isHeader || first.offset != 0L) throw IOException("The video didn't start with its header")
        Header(first.bytes, SegmentIndex.parse(first.bytes) ?: throw IOException("The video has no index")).also { header = it }
    }

    private companion object {
        const val HEADER_TIMEOUT_MS = 20_000L
    }
}

@OptIn(UnstableApi::class)
internal class VideoPictureDataSource(
    private val length: Long?,
    private val header: () -> VideoPictureDataSourceFactory.Header,
    private val picture: (startMs: Long) -> kotlinx.coroutines.flow.Flow<StreamPiece>,
) : BaseDataSource(/* isNetwork = */ true) {

    private sealed interface Packet {
        class Piece(val piece: StreamPiece) : Packet
        class Failed(val error: Throwable) : Packet
        data object End : Packet
    }

    private var uri: Uri? = null
    private var opened = false
    private var position = 0L
    private var remaining = C.LENGTH_UNSET.toLong()
    private var scope: CoroutineScope? = null
    private var queue: LinkedBlockingQueue<Packet>? = null
    private var buffer = ByteArray(0)
    private var bufferAt = 0
    private var head: VideoPictureDataSourceFactory.Header? = null

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        if (length != null && dataSpec.position > length) {
            throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        val h = interruptible { header() }
        head = h
        position = dataSpec.position
        remaining = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            length != null -> length - position
            else -> C.LENGTH_UNSET.toLong()
        }
        buffer = ByteArray(0)
        bufferAt = 0
        if (position < h.bytes.size) {
            buffer = h.bytes
            bufferAt = position.toInt()
        }
        opened = true
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(target: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        while (bufferAt >= buffer.size) {
            // The stream only starts once the header is used up: often nothing after it is needed.
            if (!next()) return C.RESULT_END_OF_INPUT
        }
        var n = minOf(length, buffer.size - bufferAt)
        if (remaining != C.LENGTH_UNSET.toLong()) n = minOf(n.toLong(), remaining).toInt()
        buffer.copyInto(target, offset, bufferAt, bufferAt + n)
        bufferAt += n
        position += n
        if (remaining != C.LENGTH_UNSET.toLong()) remaining -= n
        bytesTransferred(n)
        return n
    }

    /** Gets the piece that holds [position]. False at the end of the video. */
    private fun next(): Boolean {
        val packets = queue ?: startStream()
        while (true) {
            val packet = interruptible { packets.take() }
            when (packet) {
                Packet.End -> {
                    if (remaining > 0) throw IOException("The video ended too early")
                    return false
                }
                is Packet.Failed -> throw IOException("The video stopped", packet.error)
                is Packet.Piece -> {
                    val piece = packet.piece
                    // The header was already served; pieces before the wanted byte aren't needed.
                    if (piece.isHeader || piece.offset + piece.bytes.size <= position) continue
                    if (piece.offset > position) throw IOException("A part of the video is missing")
                    buffer = piece.bytes
                    bufferAt = (position - piece.offset).toInt()
                    return true
                }
            }
        }
    }

    private fun startStream(): LinkedBlockingQueue<Packet> {
        val index = checkNotNull(head).index
        val startMs = index.at(position)?.timeMs ?: 0L
        // Few pieces: at 4K each can be several megabytes.
        val packets = LinkedBlockingQueue<Packet>(2)
        queue = packets
        val s = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scope = it }
        s.launch {
            try {
                picture(startMs).musicFirst().collect { runInterruptible { packets.put(Packet.Piece(it)) } }
                runInterruptible { packets.put(Packet.End) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                runInterruptible { packets.put(Packet.Failed(e)) }
            }
        }
        return packets
    }

    private fun <T> interruptible(block: () -> T): T = try {
        block()
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw java.io.InterruptedIOException().apply { initCause(e) }
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        throw IOException("The video couldn't be opened", e)
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        scope?.cancel()
        scope = null
        queue = null
        head = null
        buffer = ByteArray(0)
        bufferAt = 0
        uri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}
