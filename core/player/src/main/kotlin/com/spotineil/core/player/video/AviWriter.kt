package com.spotineil.core.player.video

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Writes an AVI file with H.264 pictures and MP3 sound (Android has no writer for it). AVI has no
 * times: every picture is shown for [frameUs]. Where one is missing, an empty picture keeps the
 * last one on screen, so the sound stays in step. Add samples in order, then [finish].
 */
internal class AviWriter(
    file: File,
    private val width: Int,
    private val height: Int,
    private val frameUs: Int,
    private val sound: Mp3Frames.Format,
    private val maxBytes: Long = MAX_BYTES,
) : Closeable {

    private class Entry(val audio: Boolean, val key: Boolean, val offset: Int, val size: Int)

    private val out = RandomAccessFile(file, "rw").apply { setLength(0) }
    private val entries = ArrayList<Entry>()
    private var frames = 0
    private var audioFrames = 0
    private var biggestFrame = 0
    private val moviStart: Long

    init {
        out.write(header())
        out.write(ascii("LIST"))
        out.write(int(0))
        moviStart = out.filePointer
        out.write(ascii("movi"))
    }

    /** How far the pictures and the sound go so far. */
    val videoUs: Long get() = frames.toLong() * frameUs
    val audioUs: Long get() = audioFrames.toLong() * sound.samples * 1_000_000L / sound.sampleRate

    /** Adds the picture for place [slot] (0, 1, 2, …), with empty pictures for any places before it. */
    fun addVideo(slot: Long, key: Boolean, data: ByteArray, length: Int) {
        while (frames < slot) addFrame(false, data, 0)
        addFrame(key, data, length)
    }

    private fun addFrame(key: Boolean, data: ByteArray, length: Int) {
        chunk("00dc", audio = false, key = key, data = data, length = length)
        biggestFrame = maxOf(biggestFrame, length)
        frames++
    }

    /** Adds one MP3 frame. */
    fun addAudio(data: ByteArray, length: Int) {
        chunk("01wb", audio = true, key = true, data = data, length = length)
        audioFrames++
    }

    private fun chunk(id: String, audio: Boolean, key: Boolean, data: ByteArray, length: Int) {
        // Room is also needed for the index. Players only reliably read AVI files up to 2 GB.
        if (out.filePointer + length + 16L * (entries.size + 2) > maxBytes) throw TooBigException()
        entries += Entry(audio, key, (out.filePointer - moviStart).toInt(), length)
        out.write(ascii(id))
        out.write(int(length))
        out.write(data, 0, length)
        if (length % 2 == 1) out.write(0)
    }

    class TooBigException : IOException("The video is too big for an AVI file")

    fun finish() {
        val moviEnd = out.filePointer
        val index = ByteBuffer.allocate(8 + entries.size * 16).order(ByteOrder.LITTLE_ENDIAN)
        index.put(ascii("idx1")).putInt(entries.size * 16)
        for (e in entries) {
            index.put(ascii(if (e.audio) "01wb" else "00dc")).putInt(if (e.key) 0x10 else 0).putInt(e.offset).putInt(e.size)
        }
        out.write(index.array())
        val end = out.filePointer
        out.seek(0)
        out.write(header(riffSize = (end - 8).toInt()))
        out.seek(moviStart - 4)
        out.write(int((moviEnd - moviStart).toInt()))
        out.seek(end)
    }

    override fun close() = out.close()

    private fun header(riffSize: Int = 0): ByteArray {
        val avih = le(56) {
            putInt(frameUs).putInt(0).putInt(0)
            putInt(0x10 or 0x100) // it has an index, and sound and picture are mixed
            putInt(frames).putInt(0).putInt(2).putInt(biggestFrame).putInt(width).putInt(height)
        }
        val videoHeader = le(56) {
            put(ascii("vids")).put(ascii("H264")).putInt(0).putInt(0).putInt(0)
            putInt(frameUs).putInt(1_000_000).putInt(0).putInt(frames)
            putInt(biggestFrame).putInt(-1).putInt(0)
            putShort(0).putShort(0).putShort(width.toShort()).putShort(height.toShort())
        }
        val videoFormat = le(40) {
            putInt(40).putInt(width).putInt(height).putShort(1).putShort(24)
            put(ascii("H264")).putInt(width * height * 3)
        }
        val audioHeader = le(56) {
            put(ascii("auds")).putInt(0).putInt(0).putInt(0).putInt(0)
            // Each chunk is one MP3 frame, which always holds the same number of samples.
            putInt(sound.samples).putInt(sound.sampleRate).putInt(0).putInt(audioFrames)
            putInt(2_048).putInt(-1).putInt(0)
        }
        val audioFormat = le(30) {
            putShort(0x55).putShort(sound.channels.toShort()).putInt(sound.sampleRate)
            putInt(sound.bitrate / 8).putShort(sound.samples.toShort()).putShort(0).putShort(12)
            putShort(1).putInt(2).putShort(sound.samples.toShort()).putShort(1).putShort(0)
        }
        val headers = list(
            "hdrl",
            box("avih", avih),
            list("strl", box("strh", videoHeader), box("strf", videoFormat)),
            list("strl", box("strh", audioHeader), box("strf", audioFormat)),
        )
        return ascii("RIFF") + int(riffSize) + ascii("AVI ") + headers
    }

    companion object {
        private const val MAX_BYTES = 2_000_000_000L

        private fun ascii(s: String) = s.toByteArray(Charsets.US_ASCII)
        private fun int(v: Int): ByteArray = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
        private fun le(size: Int, fill: ByteBuffer.() -> Unit): ByteArray =
            ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()

        private fun box(id: String, body: ByteArray): ByteArray =
            ascii(id) + int(body.size) + body + (if (body.size % 2 == 1) ByteArray(1) else ByteArray(0))

        private fun list(type: String, vararg children: ByteArray): ByteArray {
            val body = ByteArrayOutputStream().apply {
                write(ascii(type))
                children.forEach(::write)
            }
            return ascii("LIST") + int(body.size()) + body.toByteArray()
        }
    }
}

/** Reads an MP3 file frame by frame (MPEG-1, 2 and 2.5 Layer III, as our converter writes). */
internal class Mp3Frames(input: InputStream) : Closeable {
    data class Format(val sampleRate: Int, val channels: Int, val bitrate: Int, val samples: Int)

    private val input = input.buffered()
    private val head = ByteArray(4)

    /** The frame that [next] read last. */
    var frame = ByteArray(0)
        private set
    var format: Format? = null
        private set

    /** Reads the next frame and returns its length, or -1 at the end. */
    fun next(): Int {
        if (!fill(head, 0, 4)) return -1
        if (format == null && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) {
            // The title and artist in front: not sound. Its size has 7 bits in each byte.
            val rest = ByteArray(6)
            if (!fill(rest, 0, 6)) return -1
            var skip = 0L
            for (i in 2..5) skip = (skip shl 7) or (rest[i].toLong() and 0x7F)
            while (skip > 0) {
                val n = input.skip(skip)
                if (n > 0) skip -= n else if (input.read() < 0) return -1 else skip--
            }
            if (!fill(head, 0, 4)) return -1
        }
        val h = ByteBuffer.wrap(head).int
        val version = (h ushr 19) and 3 // 3 = MPEG-1, 2 = MPEG-2, 0 = MPEG-2.5
        val layer = (h ushr 17) and 3
        val bitrateIndex = (h ushr 12) and 15
        val rateIndex = (h ushr 10) and 3
        if (h ushr 21 != 0x7FF || version == 1 || layer != 1 || bitrateIndex !in 1..14 || rateIndex == 3) {
            throw IOException("Not an MP3 frame")
        }
        val bitrate = (if (version == 3) BITRATES_1 else BITRATES_2)[bitrateIndex] * 1000
        val sampleRate = RATES[rateIndex] shr (if (version == 3) 0 else if (version == 2) 1 else 2)
        val samples = if (version == 3) 1152 else 576
        val length = samples / 8 * bitrate / sampleRate + ((h ushr 9) and 1)
        if (format == null) format = Format(sampleRate, if ((h ushr 6) and 3 == 3) 1 else 2, bitrate, samples)
        if (frame.size < length) frame = ByteArray(length)
        head.copyInto(frame)
        // The very last frame can be cut off: leave it out.
        return if (fill(frame, 4, length - 4)) length else -1
    }

    private fun fill(target: ByteArray, offset: Int, length: Int): Boolean {
        var done = 0
        while (done < length) {
            val n = try {
                input.read(target, offset + done, length - done)
            } catch (_: EOFException) {
                -1
            }
            if (n < 0) return false
            done += n
        }
        return true
    }

    override fun close() = input.close()

    private companion object {
        val BITRATES_1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        val BITRATES_2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
        val RATES = intArrayOf(44_100, 48_000, 32_000)
    }
}
