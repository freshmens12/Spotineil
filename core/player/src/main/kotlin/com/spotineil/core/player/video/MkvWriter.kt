package com.spotineil.core.player.video

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * Writes a Matroska (.mkv) file: picture and sound go in exactly as they are, whatever their type
 * (Android's own writer can't do that). Add samples in time order, then [finish].
 */
internal class MkvWriter(file: File, private val title: String, private val video: Video, private val audio: Audio) : Closeable {

    class Video(val codec: String, val private: ByteArray?, val width: Int, val height: Int)

    class Audio(
        val codec: String,
        val private: ByteArray?,
        val sampleRate: Int,
        val channels: Int,
        /** Sound at the start that isn't meant to be heard, and how much to read before a jump (Opus). */
        val delayNs: Long = 0,
        val preRollNs: Long = 0,
    )

    private val out = RandomAccessFile(file, "rw").apply { setLength(0) }
    private val cluster = ByteArrayOutputStream()
    private var clusterTime = -1L
    private var clusterKeyTime = -1L
    private val cues = mutableListOf<Pair<Long, Long>>() // time, position in the segment
    private var endMs = 0L

    private val segmentSizeAt: Long
    private val segmentStart: Long
    private val seekAt: Long
    private val infoAt: Long
    private val durationAt: Long
    private val tracksAt: Long

    init {
        out.write(
            master(
                0x1A45DFA3,
                number(0x4286, 1), number(0x42F7, 1), number(0x42F2, 4), number(0x42F3, 8),
                text(0x4282, "matroska"), number(0x4287, 4), number(0x4285, 2),
            ),
        )
        out.write(id(0x18538067))
        segmentSizeAt = out.filePointer
        out.write(size8(0))
        segmentStart = out.filePointer
        // Where everything is: filled in at the end, so it has a fixed size.
        seekAt = out.filePointer
        out.write(seekHead(0, 0, 0))
        infoAt = out.filePointer
        val info = master(
            0x1549A966,
            number(0x2AD7B1, 1_000_000), text(0x7BA9, title), text(0x4D80, APP), text(0x5741, APP),
            element(0x4489, ByteArray(8)), // the length in ms, known at the end
        )
        out.write(info)
        durationAt = out.filePointer - 8
        tracksAt = out.filePointer
        out.write(master(0x1654AE6B, videoTrack(), audioTrack()))
    }

    private fun videoTrack(): ByteArray = master(
        0xAE,
        number(0xD7, VIDEO), number(0x73C5, VIDEO), number(0x83, 1), number(0x9C, 0), text(0x86, video.codec),
        video.private?.let { element(0x63A2, it) } ?: ByteArray(0),
        master(0xE0, number(0xB0, video.width.toLong()), number(0xBA, video.height.toLong())),
    )

    private fun audioTrack(): ByteArray = master(
        0xAE,
        number(0xD7, AUDIO), number(0x73C5, AUDIO), number(0x83, 2), number(0x9C, 0), text(0x86, audio.codec),
        audio.private?.let { element(0x63A2, it) } ?: ByteArray(0),
        if (audio.delayNs > 0) number(0x56AA, audio.delayNs) else ByteArray(0),
        if (audio.preRollNs > 0) number(0x56BB, audio.preRollNs) else ByteArray(0),
        master(
            0xE1,
            element(0xB5, ByteBuffer.allocate(8).putDouble(audio.sampleRate.toDouble()).array()),
            number(0x9F, audio.channels.toLong()),
        ),
    )

    fun addVideo(timeMs: Long, key: Boolean, data: ByteArray, length: Int) = add(VIDEO, timeMs, key, data, length)

    fun addAudio(timeMs: Long, data: ByteArray, length: Int) = add(AUDIO, timeMs, true, data, length)

    private fun add(track: Long, timeMs: Long, key: Boolean, data: ByteArray, length: Int) {
        val relative = timeMs - clusterTime
        val jumpPoint = track == VIDEO && key
        // A block's time is only 16 bits from its cluster's. Pictures can be a little out of order.
        if (clusterTime < 0 || jumpPoint || relative > MAX_CLUSTER_MS || relative < -MAX_CLUSTER_MS) {
            flush()
            clusterTime = maxOf(0L, timeMs)
            if (jumpPoint) clusterKeyTime = clusterTime
        }
        cluster.write(id(0xA3))
        cluster.write(size(length + 4L))
        cluster.write(0x80 or track.toInt())
        val rel = (timeMs - clusterTime).toInt()
        cluster.write(rel shr 8)
        cluster.write(rel)
        cluster.write(if (key) 0x80 else 0)
        cluster.write(data, 0, length)
        endMs = maxOf(endMs, timeMs)
    }

    private fun flush() {
        if (clusterTime < 0) return
        if (clusterKeyTime >= 0) cues += clusterKeyTime to (out.filePointer - segmentStart)
        val time = number(0xE7, clusterTime)
        out.write(id(0x1F43B675))
        out.write(size8(time.size.toLong() + cluster.size()))
        out.write(time)
        out.write(cluster.toByteArray())
        cluster.reset()
        clusterTime = -1
        clusterKeyTime = -1
    }

    /** Writes the rest and fills in what is only known now. */
    fun finish(durationMs: Long = endMs) {
        flush()
        val cuesAt = out.filePointer
        out.write(
            master(
                0x1C53BB6B,
                *cues.map { (time, position) ->
                    master(0xBB, number(0xB3, time), master(0xB7, number(0xF7, VIDEO), number(0xF1, position)))
                }.toTypedArray(),
            ),
        )
        val end = out.filePointer
        out.seek(segmentSizeAt)
        out.write(size8(end - segmentStart))
        out.seek(seekAt)
        out.write(seekHead(infoAt - segmentStart, tracksAt - segmentStart, cuesAt - segmentStart))
        out.seek(durationAt)
        out.write(ByteBuffer.allocate(8).putDouble(maxOf(durationMs, endMs).toDouble()).array())
        out.seek(end)
    }

    override fun close() = out.close()

    private fun seekHead(info: Long, tracks: Long, cues: Long): ByteArray {
        fun entry(target: Long, position: Long) = master(
            0x4DBB,
            element(0x53AB, id(target)),
            element(0x53AC, ByteBuffer.allocate(8).putLong(position).array()),
        )
        return master(0x114D9B74, entry(0x1549A966, info), entry(0x1654AE6B, tracks), entry(0x1C53BB6B, cues))
    }

    private companion object {
        const val APP = "Spotineil"
        const val VIDEO = 1L
        const val AUDIO = 2L
        const val MAX_CLUSTER_MS = 5_000L

        fun id(id: Long): ByteArray = bytes(id)

        /** [value] in as few bytes as it needs (at least one). */
        fun bytes(value: Long): ByteArray {
            val length = maxOf(1, (71 - java.lang.Long.numberOfLeadingZeros(value)) / 8)
            return ByteArray(length) { (value shr (8 * (length - 1 - it))).toByte() }
        }

        fun size(value: Long): ByteArray {
            var length = 1
            // All ones means "unknown", so that value needs one byte more.
            while (value >= (1L shl (7 * length)) - 1) length++
            val v = value or (1L shl (7 * length))
            return ByteArray(length) { (v shr (8 * (length - 1 - it))).toByte() }
        }

        fun size8(value: Long): ByteArray = ByteBuffer.allocate(8).putLong(value or (1L shl 56)).array()

        fun element(id: Long, body: ByteArray): ByteArray = id(id) + size(body.size.toLong()) + body

        fun number(id: Long, value: Long): ByteArray = element(id, bytes(value))

        fun text(id: Long, value: String): ByteArray = element(id, value.toByteArray(Charsets.UTF_8))

        fun master(id: Long, vararg children: ByteArray): ByteArray {
            val body = ByteArrayOutputStream()
            children.forEach(body::write)
            return element(id, body.toByteArray())
        }
    }
}
