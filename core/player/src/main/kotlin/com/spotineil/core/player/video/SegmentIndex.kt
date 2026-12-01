package com.spotineil.core.player.video

/**
 * Where each part of a video starts, in bytes and in time, read from the index in the file's
 * header ("Cues" in WebM, "sidx" in MP4). The player asks for bytes; YouTube's stream is asked
 * for a time. This turns one into the other.
 */
internal class SegmentIndex(entries: List<Entry>) {
    class Entry(val offset: Long, val timeMs: Long)

    val entries: List<Entry> = entries.sortedBy { it.offset }

    /** The part that holds the byte at [offset]. */
    fun at(offset: Long): Entry? = entries.lastOrNull { it.offset <= offset }

    companion object {
        /** Reads the index in [header] (the start of the file), or null when there is none. */
        fun parse(header: ByteArray): SegmentIndex? = try {
            val entries = if (header.size > 4 && u32(header, 0) == EBML) webm(header) else mp4(header)
            entries.takeIf { it.isNotEmpty() }?.let(::SegmentIndex)
        } catch (_: IndexOutOfBoundsException) {
            null // cut short
        }

        // ------------------------------------------------------------------------------ WebM

        private const val EBML = 0x1A45DFA3L
        private const val SEGMENT = 0x18538067L
        private const val INFO = 0x1549A966L
        private const val TIMESTAMP_SCALE = 0x2AD7B1L
        private const val CUES = 0x1C53BB6BL
        private const val CUE_POINT = 0xBBL
        private const val CUE_TIME = 0xB3L
        private const val CUE_TRACK_POSITIONS = 0xB7L
        private const val CUE_CLUSTER_POSITION = 0xF1L
        private const val CLUSTER = 0x1F43B675L

        private fun webm(data: ByteArray): List<Entry> {
            var scale = 1_000_000L
            var segmentStart = -1
            val found = mutableListOf<Pair<Long, Long>>() // time, position in the segment
            var pos = 0
            while (pos < data.size) {
                val (id, afterId) = elementId(data, pos)
                val (size, body) = elementSize(data, afterId)
                when (id) {
                    SEGMENT -> {
                        segmentStart = body
                        pos = body
                        continue
                    }
                    INFO -> children(data, body, size) { child, at, length ->
                        if (child == TIMESTAMP_SCALE) scale = number(data, at, length)
                    }
                    CUES -> children(data, body, size) { point, at, length ->
                        if (point == CUE_POINT) {
                            var time = -1L
                            var position = -1L
                            children(data, at, length.toLong()) { child, childAt, childLength ->
                                if (child == CUE_TIME) time = number(data, childAt, childLength)
                                if (child == CUE_TRACK_POSITIONS && position < 0) {
                                    children(data, childAt, childLength.toLong()) { c, cAt, cLength ->
                                        if (c == CUE_CLUSTER_POSITION) position = number(data, cAt, cLength)
                                    }
                                }
                            }
                            if (time >= 0 && position >= 0) found += time to position
                        }
                    }
                    CLUSTER -> break
                }
                if (size < 0) break
                pos = Math.addExact(body.toLong(), size).takeIf { it <= data.size }?.toInt() ?: break
            }
            if (segmentStart < 0) return emptyList()
            return found.map { (time, position) -> Entry(segmentStart + position, time * scale / 1_000_000L) }
        }

        private fun children(data: ByteArray, start: Int, size: Long, each: (id: Long, at: Int, length: Int) -> Unit) {
            if (size < 0 || start + size > data.size) throw IndexOutOfBoundsException()
            val end = start + size.toInt()
            var pos = start
            while (pos < end) {
                val (id, afterId) = elementId(data, pos)
                val (length, body) = elementSize(data, afterId)
                if (length < 0 || body + length > end) throw IndexOutOfBoundsException()
                each(id, body, length.toInt())
                pos = body + length.toInt()
            }
        }

        private fun elementId(data: ByteArray, pos: Int): Pair<Long, Int> {
            val length = Integer.numberOfLeadingZeros(data[pos].toInt() and 0xFF) - 23
            if (length > 4) throw IndexOutOfBoundsException()
            return number(data, pos, length) to pos + length
        }

        /** The size, or -1 when the file doesn't say (it runs to the end). */
        private fun elementSize(data: ByteArray, pos: Int): Pair<Long, Int> {
            val first = data[pos].toInt() and 0xFF
            val length = Integer.numberOfLeadingZeros(first) - 23
            if (length > 8) throw IndexOutOfBoundsException()
            val mask = (1L shl (7 * length)) - 1
            val value = number(data, pos, length) and mask
            return (if (value == mask) -1L else value) to pos + length
        }

        private fun number(data: ByteArray, pos: Int, length: Int): Long {
            var value = 0L
            for (i in pos until pos + length) value = (value shl 8) or (data[i].toLong() and 0xFF)
            return value
        }

        // ------------------------------------------------------------------------------- MP4

        private fun u16(d: ByteArray, p: Int): Int = number(d, p, 2).toInt()
        private fun u32(d: ByteArray, p: Int): Long = number(d, p, 4)

        private fun mp4(data: ByteArray): List<Entry> {
            var pos = 0
            while (pos + 8 <= data.size) {
                var size = u32(data, pos)
                var head = 8
                if (size == 1L) {
                    size = number(data, pos + 8, 8)
                    head = 16
                }
                if (size < head) return emptyList()
                if (u32(data, pos + 4) == 0x73696478L) return sidx(data, pos + head, pos + size) // "sidx"
                if (pos + size > data.size) return emptyList()
                pos += size.toInt()
            }
            return emptyList()
        }

        private fun sidx(data: ByteArray, start: Int, boxEnd: Long): List<Entry> {
            val version = data[start].toInt()
            val timescale = u32(data, start + 8)
            if (timescale <= 0) return emptyList()
            val wide = if (version == 0) 4 else 8
            var time = number(data, start + 12, wide)
            var offset = boxEnd + number(data, start + 12 + wide, wide)
            var pos = start + 12 + 2 * wide + 2
            val count = u16(data, pos)
            pos += 2
            return List(count) {
                val size = u32(data, pos)
                // The top bit means "another index": YouTube's files only have one.
                if (size and 0x80000000L != 0L) return emptyList()
                val entry = Entry(offset, time * 1000 / timescale)
                offset += size
                time += u32(data, pos + 4)
                pos += 12
                entry
            }
        }
    }
}
