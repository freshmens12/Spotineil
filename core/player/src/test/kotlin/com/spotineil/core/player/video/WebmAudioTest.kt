package com.spotineil.core.player.video

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WebmAudioTest {

    @get:Rule val folder = TemporaryFolder()

    private class Packet(val time: Long, val data: List<Byte>) {
        override fun equals(other: Any?) = other is Packet && other.time == time && other.data == data
        override fun hashCode() = time.hashCode()
        override fun toString() = "$time:${data.size}"
    }

    private fun sample(time: Long) = ByteArray(20 + (time % 300).toInt()) { (it + time).toByte() }

    /** A real file with picture and sound, and where its first later cluster starts. */
    private fun file(): ByteArray {
        val f = folder.newFile()
        MkvWriter(
            f, "Test",
            MkvWriter.Video("V_VP9", null, 64, 64),
            MkvWriter.Audio("A_OPUS", ByteArray(19), 48_000, 2, 6_500_000, 80_000_000),
        ).use { w ->
            for (t in 0L until 15_000L step 20) {
                if (t % 5_000 == 0L) w.addVideo(t, true, ByteArray(70_000), 70_000)
                w.addAudio(t, sample(t), sample(t).size)
            }
            w.finish()
        }
        return f.readBytes()
    }

    private fun read(pieces: List<ByteArray>): List<Packet> {
        val out = mutableListOf<Packet>()
        val webm = WebmAudio(track = 2) { time, data, offset, length -> out += Packet(time, data.copyOfRange(offset, offset + length).toList()) }
        pieces.forEach(webm::add)
        return out
    }

    private fun expected(from: Long = 0) = (from until 15_000L step 20).map { Packet(it, sample(it).toList()) }

    @Test
    fun `finds every packet however the stream is cut up`() {
        val bytes = file()
        assertEquals(expected(), read(listOf(bytes)))
        for (size in listOf(1, 7, 1_000, 65_536)) {
            assertEquals(expected(), read((bytes.indices step size).map { bytes.copyOfRange(it, minOf(it + size, bytes.size)) }))
        }
    }

    @Test
    fun `reads from the middle after the header`() {
        val bytes = file()
        val clusters = (0 until bytes.size - 4).filter { i ->
            bytes[i] == 0x1F.toByte() && bytes[i + 1] == 0x43.toByte() && bytes[i + 2] == 0xB6.toByte() && bytes[i + 3] == 0x75.toByte()
        }
        val header = bytes.copyOf(clusters.first())
        assertEquals(expected(from = 5_000), read(listOf(header, bytes.copyOfRange(clusters[1], bytes.size))))
    }

    @Test
    fun `something else is refused`() {
        assertThrows(IOException::class.java) { read(listOf(ByteArray(100))) }
    }
}
