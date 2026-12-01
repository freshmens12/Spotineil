package com.spotineil.core.player.video

import java.io.IOException

/**
 * Takes the sound packets out of a WebM stream while it is still arriving: no file and no waiting
 * for the rest. The stream can start in the middle (its header first, then any later part).
 * [onPacket] gets each packet's time and where it is in the array, which is reused afterwards.
 */
internal class WebmAudio(
    /** The track to read, or null when there is only one. */
    private val track: Int? = null,
    private val onPacket: (timeMs: Long, data: ByteArray, offset: Int, length: Int) -> Unit,
) {
    private var buffer = ByteArray(64 * 1024)
    private var from = 0
    private var to = 0
    private var skip = 0L
    private var scale = 1_000_000L
    private var clusterTime = 0L

    /** Adds the next bytes. Throws when this isn't a WebM stream it can read. */
    fun add(bytes: ByteArray) {
        if (to + bytes.size > buffer.size) {
            val kept = to - from
            val target = if (kept + bytes.size > buffer.size) ByteArray((kept + bytes.size) * 2) else buffer
            buffer.copyInto(target, 0, from, to)
            buffer = target
            from = 0
            to = kept
        }
        bytes.copyInto(buffer, to)
        to += bytes.size
        while (next()) Unit
    }

    /** Reads one element. False when more bytes are needed first. */
    private fun next(): Boolean {
        if (skip > 0) {
            val n = minOf(skip, (to - from).toLong()).toInt()
            from += n
            skip -= n
            return skip == 0L && n > 0
        }
        if (from >= to) return false
        val idLength = lengthOf(buffer[from], 4)
        if (from + idLength >= to) return false
        val sizeAt = from + idLength
        val sizeLength = lengthOf(buffer[sizeAt], 8)
        val body = sizeAt + sizeLength
        if (body > to) return false
        val id = number(from, idLength)
        val mask = (1L shl (7 * sizeLength)) - 1
        val size = number(sizeAt, sizeLength) and mask
        when (id) {
            // Only the parts inside these matter, so just step in (their size can be unknown).
            SEGMENT, INFO, CLUSTER, BLOCK_GROUP -> from = body
            TIMESTAMP_SCALE, TIMESTAMP, SIMPLE_BLOCK, BLOCK -> {
                if (size > MAX_ELEMENT) throw IOException("Unreadable WebM sound")
                val end = body + size.toInt()
                if (end > to) return false
                when (id) {
                    TIMESTAMP_SCALE -> scale = number(body, size.toInt())
                    TIMESTAMP -> clusterTime = number(body, size.toInt())
                    else -> block(body, end)
                }
                from = end
            }
            else -> {
                if (size == mask) throw IOException("Unreadable WebM sound")
                from = body
                skip = size
            }
        }
        return true
    }

    private fun block(start: Int, end: Int) {
        val numberLength = lengthOf(buffer[start], 8)
        val data = start + numberLength + 3
        if (data > end) throw IOException("Unreadable WebM sound")
        val number = number(start, numberLength) and ((1L shl (7 * numberLength)) - 1)
        if (track != null && number != track.toLong()) return
        // Several packets in one block: YouTube doesn't do that.
        if (buffer[data - 1].toInt() and 0x06 != 0) throw IOException("Unreadable WebM sound")
        val relative = number(data - 3, 2).toShort()
        onPacket((clusterTime + relative) * scale / 1_000_000L, buffer, data, end - data)
    }

    private fun lengthOf(first: Byte, most: Int): Int {
        val length = Integer.numberOfLeadingZeros(first.toInt() and 0xFF) - 23
        if (length > most) throw IOException("Unreadable WebM sound")
        return length
    }

    private fun number(at: Int, length: Int): Long {
        var value = 0L
        for (i in at until at + length) value = (value shl 8) or (buffer[i].toLong() and 0xFF)
        return value
    }

    private companion object {
        const val SEGMENT = 0x18538067L
        const val INFO = 0x1549A966L
        const val TIMESTAMP_SCALE = 0x2AD7B1L
        const val CLUSTER = 0x1F43B675L
        const val TIMESTAMP = 0xE7L
        const val SIMPLE_BLOCK = 0xA3L
        const val BLOCK_GROUP = 0xA0L
        const val BLOCK = 0xA1L
        const val MAX_ELEMENT = 1L shl 20
    }
}
