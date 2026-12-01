package com.spotineil.core.player.video

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SegmentIndexTest {

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private fun join(vararg parts: ByteArray) = ByteArrayOutputStream().apply { parts.forEach(::write) }.toByteArray()

    /** An EBML element with an 8-byte size, as YouTube writes the big ones. */
    private fun element(id: ByteArray, body: ByteArray) =
        join(id, ByteBuffer.allocate(8).putLong(0x0100000000000000L or body.size.toLong()).array(), body)

    /** An EBML element with a 1-byte size. */
    private fun small(id: Int, body: ByteArray) = join(bytes(id), bytes(0x80 or body.size), body)

    private fun cue(time: Int, position: Int): ByteArray {
        fun number(n: Int) = ByteBuffer.allocate(4).putInt(n).array()
        val positions = small(0xB7, join(small(0xF7, bytes(1)), small(0xF1, number(position))))
        return small(0xBB, join(small(0xB3, number(time)), positions))
    }

    private fun webm(): Pair<ByteArray, Int> {
        val ebml = element(bytes(0x1A, 0x45, 0xDF, 0xA3), ByteArray(10))
        val info = element(bytes(0x15, 0x49, 0xA9, 0x66), join(bytes(0x2A, 0xD7, 0xB1), bytes(0x83), bytes(0x0F, 0x42, 0x40)))
        val cues = element(bytes(0x1C, 0x53, 0xBB, 0x6B), join(cue(0, 700), cue(5_000, 90_000), cue(10_010, 250_000)))
        // The segment's size covers the whole video, far past this header.
        val segment = join(bytes(0x18, 0x53, 0x80, 0x67), bytes(0x01, 0, 0, 0, 0x01, 0xCB, 0x70, 0x00))
        return join(ebml, segment, info, cues) to ebml.size + segment.size
    }

    @Test
    fun `reads a WebM index, counted from the start of the segment`() {
        val (header, segmentStart) = webm()
        val index = SegmentIndex.parse(header)!!
        assertEquals(listOf(0L, 5_000L, 10_010L), index.entries.map { it.timeMs })
        assertEquals(listOf(700L, 90_000L, 250_000L).map { it + segmentStart }, index.entries.map { it.offset })
        assertEquals(5_000L, index.at(90_000L + segmentStart)!!.timeMs)
        assertEquals(5_000L, index.at(249_999L + segmentStart)!!.timeMs)
        assertNull(index.at(10))
    }

    @Test
    fun `reads an MP4 index in both versions`() {
        for (version in 0..1) {
            val wide = if (version == 0) 4 else 8
            val body = ByteBuffer.allocate(12 + 2 * wide + 4 + 2 * 12)
            body.putInt(version shl 24).putInt(1).putInt(90_000)
            if (version == 0) body.putInt(0).putInt(100) else body.putLong(0).putLong(100)
            body.putShort(0).putShort(2)
            body.putInt(40_000).putInt(450_000).putInt(0)
            body.putInt(60_000).putInt(450_000).putInt(0)
            fun box(type: String, content: ByteArray) =
                join(ByteBuffer.allocate(4).putInt(8 + content.size).array(), type.toByteArray(), content)
            val header = join(box("ftyp", ByteArray(16)), box("moov", ByteArray(300)), box("sidx", body.array()))
            val index = SegmentIndex.parse(header)!!
            assertEquals(listOf(0L, 5_000L), index.entries.map { it.timeMs })
            assertEquals(listOf(header.size + 100L, header.size + 40_100L), index.entries.map { it.offset })
        }
    }

    @Test
    fun `a header that is cut short or isn't a video has no index`() {
        val (header, _) = webm()
        assertNull(SegmentIndex.parse(header.copyOf(header.size - 5)))
        assertNull(SegmentIndex.parse(ByteArray(0)))
        assertNull(SegmentIndex.parse(ByteArray(64)))
        assertNull(SegmentIndex.parse("not a video at all".toByteArray()))
    }
}
