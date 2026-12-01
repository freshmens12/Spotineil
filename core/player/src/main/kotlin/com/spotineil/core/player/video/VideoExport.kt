package com.spotineil.core.player.video

import android.content.Context
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.spotineil.core.model.VideoFileFormat
import com.spotineil.core.model.VideoSize
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Turns a downloaded picture and sound (two files) into one video file. Nothing here uses the network. */
@OptIn(UnstableApi::class)
object VideoExport {

    private val codecs by lazy { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos }

    /** Whether this phone can turn a video of this size into H.264 (for MP4, MOV and AVI). */
    fun canConvert(size: VideoSize): Boolean {
        fun supports(encoder: Boolean, mime: String) = codecs.any { info ->
            info.isEncoder == encoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) } &&
                runCatching {
                    info.getCapabilitiesForType(mime).videoCapabilities?.isSizeSupported(size.width, size.height) == true
                }.getOrDefault(false)
        }
        val sources = if (size.mimeType == MimeTypes.VIDEO_WEBM) {
            listOf(MediaFormat.MIMETYPE_VIDEO_VP9)
        } else {
            listOf(MediaFormat.MIMETYPE_VIDEO_AVC, MediaFormat.MIMETYPE_VIDEO_AV1)
        }
        return supports(true, MediaFormat.MIMETYPE_VIDEO_AVC) && sources.any { supports(false, it) }
    }

    /** About how big the finished file will be ([downloadBytes] is the picture and sound together). */
    fun expectedBytes(size: VideoSize, format: VideoFileFormat, downloadBytes: Long, durationMs: Long): Long =
        if (format.needsH264) (h264Bitrate(size, durationMs) + 256_000L) * durationMs / 8_000 else downloadBytes

    /**
     * H.264 needs about twice as much as the VP9 or AV1 it comes from to look the same. Much more
     * only makes the file bigger: it can't look better than what it was made from.
     */
    internal fun h264Bitrate(size: VideoSize, durationMs: Long): Int {
        val (least, most) = when {
            size.quality <= 480 -> 1_200_000 to 2_500_000
            size.quality <= 720 -> 2_500_000 to 5_000_000
            size.quality <= 1080 -> 4_000_000 to 10_000_000
            size.quality <= 1440 -> 8_000_000 to 20_000_000
            else -> 16_000_000 to 40_000_000
        }
        val source = size.bytes?.takeIf { durationMs > 0 }?.let { it * 8_000 / durationMs } ?: return most
        return (source * 5 / 2).coerceIn(least.toLong(), most.toLong()).toInt()
    }

    // ---------------------------------------------------------------------------------- reading

    /** One track of a file, sample by sample. */
    private class Samples(file: File, kind: String) : Closeable {
        private val extractor = MediaExtractor()
        val format: MediaFormat
        private var buffer = ByteBuffer.allocate(256 * 1024)
        val data: ByteArray get() = buffer.array()

        init {
            try {
                extractor.setDataSource(file.path)
                val track = (0 until extractor.trackCount).firstOrNull {
                    extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(kind) == true
                } ?: throw IOException("No $kind in the file")
                extractor.selectTrack(track)
                format = extractor.getTrackFormat(track)
            } catch (t: Throwable) {
                extractor.release()
                throw t
            }
        }

        val mime: String get() = format.getString(MediaFormat.KEY_MIME).orEmpty()

        /** The time of the sample that [read] gives, or -1 at the end. */
        val timeUs: Long get() = extractor.sampleTime
        val isKey: Boolean get() = extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0

        /** Reads this sample into [data] and returns its length. */
        fun read(): Int {
            val size = extractor.sampleSize
            if (size > MAX_SAMPLE_BYTES) throw IOException("A picture is too big")
            if (size > buffer.capacity()) buffer = ByteBuffer.allocate((size + size / 2).toInt())
            buffer.clear()
            return extractor.readSampleData(buffer, 0)
        }

        fun advance() = extractor.advance()

        fun setting(name: String): ByteArray? = format.getByteBuffer(name)?.duplicate()?.let { b ->
            b.rewind()
            ByteArray(b.remaining()).also(b::get)
        }

        override fun close() = extractor.release()
    }

    // -------------------------------------------------------------------------------------- MKV

    /** Puts [picture] and [sound] into an MKV file exactly as they are. */
    fun toMkv(
        picture: File,
        sound: File,
        dst: File,
        title: String,
        durationMs: Long,
        checkCancelled: () -> Unit,
        onProgress: (Float) -> Unit,
    ) {
        Samples(picture, "video/").use { v ->
            Samples(sound, "audio/").use { a ->
                val h264 = v.mime == MediaFormat.MIMETYPE_VIDEO_AVC
                val (codec, private) = when (v.mime) {
                    MediaFormat.MIMETYPE_VIDEO_VP9 -> "V_VP9" to null
                    MediaFormat.MIMETYPE_VIDEO_AV1 -> "V_AV1" to (v.setting("csd-0") ?: throw IOException("No AV1 settings"))
                    MediaFormat.MIMETYPE_VIDEO_AVC -> "V_MPEG4/ISO/AVC" to H264Bytes.settings(
                        v.setting("csd-0") ?: throw IOException("No H.264 settings"),
                        v.setting("csd-1") ?: ByteArray(0),
                    )
                    else -> throw IOException("Unsupported video: ${v.mime}")
                }
                val video = MkvWriter.Video(
                    codec, private, v.format.getInteger(MediaFormat.KEY_WIDTH), v.format.getInteger(MediaFormat.KEY_HEIGHT),
                )
                MkvWriter(dst, title, video, audioSettings(a)).use { out ->
                    var count = 0
                    while (v.timeUs >= 0 || a.timeUs >= 0) {
                        if (count++ % 64 == 0) {
                            checkCancelled()
                            if (durationMs > 0) onProgress((maxOf(v.timeUs, a.timeUs) / 1000f / durationMs).coerceIn(0f, 1f))
                        }
                        val pictureNext = v.timeUs >= 0 && (a.timeUs < 0 || v.timeUs <= a.timeUs)
                        val s = if (pictureNext) v else a
                        val timeMs = (s.timeUs + 500) / 1000
                        val key = s.isKey
                        val length = s.read()
                        if (length > 0) {
                            if (!pictureNext) {
                                out.addAudio(timeMs, s.data, length)
                            } else if (h264) {
                                val sample = H264Bytes.withLengths(s.data, length)
                                out.addVideo(timeMs, key, sample, sample.size)
                            } else {
                                out.addVideo(timeMs, key, s.data, length)
                            }
                        }
                        s.advance()
                    }
                    out.finish(durationMs)
                }
            }
        }
    }

    private fun audioSettings(a: Samples): MkvWriter.Audio {
        val rate = a.format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = a.format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        return when (a.mime) {
            MediaFormat.MIMETYPE_AUDIO_OPUS -> {
                val head = opusHead(a.setting("csd-0") ?: throw IOException("No Opus settings"))
                val skip = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getShort(10).toInt() and 0xFFFF
                MkvWriter.Audio("A_OPUS", head, 48_000, channels, skip * 1_000_000_000L / 48_000, 80_000_000L)
            }
            MediaFormat.MIMETYPE_AUDIO_AAC ->
                MkvWriter.Audio("A_AAC", a.setting("csd-0") ?: throw IOException("No AAC settings"), rate, channels)
            else -> throw IOException("Unsupported sound: ${a.mime}")
        }
    }

    /** Some Android versions wrap the Opus header ("OpusHead…") in one of their own. */
    internal fun opusHead(setting: ByteArray): ByteArray {
        val marker = "OpusHead".toByteArray(Charsets.US_ASCII)
        val at = (0..setting.size - marker.size).firstOrNull { i -> marker.indices.all { setting[i + it] == marker[it] } }
            ?: throw IOException("Unknown Opus settings")
        val channels = setting.getOrNull(at + 9)?.toInt() ?: 0
        val mapping = setting.getOrNull(at + 18)?.toInt() ?: throw IOException("Unknown Opus settings")
        val length = if (mapping == 0) 19 else 21 + channels
        if (at + length > setting.size) throw IOException("Unknown Opus settings")
        return setting.copyOfRange(at, at + length)
    }

    // -------------------------------------------------------------------------------------- MP4

    /**
     * Converts to H.264 and AAC in an MP4 file, in the very same size: it fails rather than
     * quietly making the picture smaller. A picture that already is H.264 is kept as it is.
     *
     * The phone's video hardware can give up (it is busy, or doesn't like this video). Then it is
     * tried once more with Android's own software decoder first, which is slower but always there.
     */
    suspend fun toMp4(context: Context, picture: File, sound: File, dst: File, size: VideoSize, durationMs: Long, onProgress: (Float) -> Unit) {
        val result = try {
            convert(context, picture, sound, dst, size, durationMs, softwareFirst = false, onProgress)
        } catch (e: ExportException) {
            // 3xxx = reading the picture, 4xxx = making the new one, 5xxx = in between.
            if (e.errorCode !in 3000..5999) throw e
            onProgress(0f)
            convert(context, picture, sound, dst, size, durationMs, softwareFirst = true, onProgress)
        }
        if (!dst.isFile || dst.length() == 0L) throw IOException("The converted video is empty")
        // Upright videos can be stored turned, so either way round is right.
        val made = setOf(result.width, result.height)
        if (result.width > 0 && made != setOf(size.width, size.height)) {
            throw IOException("The converted video has another size: ${result.width}x${result.height}")
        }
    }

    private suspend fun convert(
        context: Context,
        picture: File,
        sound: File,
        dst: File,
        size: VideoSize,
        durationMs: Long,
        softwareFirst: Boolean,
        onProgress: (Float) -> Unit,
    ): ExportResult {
        dst.delete()
        // Transformer belongs to one thread; the work itself happens on its own ones.
        return withContext(Dispatchers.Main) {
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setAssetLoaderFactory(DefaultAssetLoaderFactory(context, decoders(context, softwareFirst), Clock.DEFAULT))
                .setEncoderFactory(
                    DefaultEncoderFactory.Builder(context)
                        .setEnableFallback(false)
                        .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(h264Bitrate(size, durationMs)).build())
                        .build(),
                )
                .build()
            coroutineScope {
                val progress = launch {
                    val holder = ProgressHolder()
                    while (true) {
                        delay(500)
                        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
                    }
                }
                try {
                    run(transformer, composition(picture, sound), dst)
                } finally {
                    progress.cancel()
                }
            }
        }
    }

    private fun decoders(context: Context, softwareFirst: Boolean) = DefaultDecoderFactory.Builder(context)
        .setEnableDecoderFallback(true)
        .apply {
            if (softwareFirst) {
                setMediaCodecSelector { mime, secure, tunneling ->
                    // sortedBy keeps Android's own order among equals.
                    MediaCodecUtil.getDecoderInfos(mime, secure, tunneling).sortedBy { if (it.softwareOnly) 0 else 1 }
                }
            }
        }
        .build()

    private fun composition(picture: File, sound: File): Composition {
        val video = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(picture))).setRemoveAudio(true).build()
        val audio = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(sound))).setRemoveVideo(true).build()
        return Composition.Builder(EditedMediaItemSequence(video), EditedMediaItemSequence(audio))
            // H.264 here has no HDR: bring its colours back to normal instead of washing them out.
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }

    private suspend fun run(transformer: Transformer, composition: Composition, dst: File): ExportResult =
        suspendCancellableCoroutine { cont ->
            transformer.addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    if (cont.isActive) cont.resume(exportResult)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    if (cont.isActive) cont.resumeWithException(exportException)
                }
            })
            // Cancelling can come from any thread, but Transformer only listens to its own.
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            cont.invokeOnCancellation { handler.post { transformer.cancel() } }
            transformer.start(composition, dst.path)
        }

    // -------------------------------------------------------------------------------------- AVI

    /** Puts the H.264 picture of [mp4] and the [mp3] sound into an AVI file. */
    fun toAvi(mp4: File, mp3: File, dst: File, checkCancelled: () -> Unit, onProgress: (Float) -> Unit) {
        val times = Samples(mp4, "video/").use { v ->
            val list = ArrayList<Long>()
            while (v.timeUs >= 0) {
                if (list.size % 256 == 0) checkCancelled()
                list += v.timeUs
                v.advance()
            }
            list.sorted()
        }
        val exactUs = exactFrameUs(times) ?: throw IOException("Unusual frame rate")

        Samples(mp4, "video/").use { v ->
            if (v.mime != MediaFormat.MIMETYPE_VIDEO_AVC) throw IOException("Not H.264: ${v.mime}")
            val settings = (v.setting("csd-0") ?: ByteArray(0)) + (v.setting("csd-1") ?: ByteArray(0))
            Mp3Frames(mp3.inputStream()).use { sound ->
                var audioLength = sound.next()
                val format = sound.format ?: throw IOException("No sound")
                val width = v.format.getInteger(MediaFormat.KEY_WIDTH)
                val height = v.format.getInteger(MediaFormat.KEY_HEIGHT)
                AviWriter(dst, width, height, Math.round(exactUs).toInt(), format).use { out ->
                    var n = 0
                    while (v.timeUs >= 0 && n < times.size) {
                        if (n % 64 == 0) {
                            checkCancelled()
                            onProgress(n.toFloat() / times.size)
                        }
                        // Pictures are stored in the order they are decoded, shown in the order of time.
                        val slot = Math.round((times[n] - minOf(0L, times.first())) / exactUs)
                        val key = v.isKey
                        val length = v.read()
                        if (length > 0) {
                            val needsSettings = key && H264Bytes.units(v.data, length).none { v.data[it.first].toInt() and 0x1F == 7 }
                            if (needsSettings) {
                                val sample = settings + v.data.copyOf(length)
                                out.addVideo(slot, true, sample, sample.size)
                            } else {
                                out.addVideo(slot, key, v.data, length)
                            }
                        }
                        while (audioLength > 0 && out.audioUs <= out.videoUs) {
                            out.addAudio(sound.frame, audioLength)
                            audioLength = sound.next()
                        }
                        v.advance()
                        n++
                    }
                    while (audioLength > 0) {
                        out.addAudio(sound.frame, audioLength)
                        audioLength = sound.next()
                    }
                    out.finish()
                }
            }
        }
    }

    /**
     * The exact time between two pictures, from all their (sorted) times, or null when it is odd.
     * YouTube rounds times to whole milliseconds: 23.976 a second becomes gaps of 41 and 42 ms. So
     * a gap only says how many pictures it is worth, and the whole length gives the exact time.
     * (Dividing the whole length by one rounded gap would be seconds off at the end of a song.)
     */
    internal fun exactFrameUs(times: List<Long>): Double? {
        val gaps = times.zipWithNext { a, b -> b - a }.filter { it > 0 }
        if (gaps.isEmpty()) return null
        val usual = gaps.sorted()[gaps.size / 2]
        if (usual !in 4_000..1_000_000) return null
        // One rounded gap isn't exact enough to count the pictures in a long gap, but the average
        // of all the ordinary ones is.
        val average = gaps.filter { it < usual * 3 / 2 }.average()
        val steps = gaps.sumOf { maxOf(1L, Math.round(it / average)) }
        return gaps.sum().toDouble() / steps
    }

    private const val MAX_SAMPLE_BYTES = 64L shl 20
}
