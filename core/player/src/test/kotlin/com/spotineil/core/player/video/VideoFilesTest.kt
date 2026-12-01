package com.spotineil.core.player.video

import com.spotineil.core.player.youtube.AudioConvert
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Writes files and reads them back with separate code, byte by byte. */
class VideoFilesTest {

    @get:Rule val folder = TemporaryFolder()

    // ---------------------------------------------------------------------------------- MKV

    private class Element(val id: Long, val start: Int, val body: Int, val end: Int)

    private fun elements(d: ByteArray, from: Int, to: Int): List<Element> {
        val out = mutableListOf<Element>()
        var p = from
        while (p < to) {
            val start = p
            val idLength = Integer.numberOfLeadingZeros(d[p].toInt() and 0xFF) - 23
            var id = 0L
            repeat(idLength) { id = (id shl 8) or (d[p++].toLong() and 0xFF) }
            val sizeLength = Integer.numberOfLeadingZeros(d[p].toInt() and 0xFF) - 23
            var size = (d[p++].toLong() and 0xFF) and ((1L shl (8 - sizeLength)) - 1)
            repeat(sizeLength - 1) { size = (size shl 8) or (d[p++].toLong() and 0xFF) }
            out += Element(id, start, p, p + size.toInt())
            p += size.toInt()
        }
        assertEquals("elements fill their parent exactly", to, p)
        return out
    }

    private fun number(d: ByteArray, e: Element) = (e.body until e.end).fold(0L) { n, i -> (n shl 8) or (d[i].toLong() and 0xFF) }

    @Test
    fun `an MKV file holds every sample at its time and can be jumped in`() {
        val file = folder.newFile("a.mkv")
        val opusHead = ByteArray(19) { it.toByte() }
        val sent = mutableListOf<Triple<Int, Long, Int>>() // track, time, length
        MkvWriter(
            file, "Tést",
            MkvWriter.Video("V_VP9", null, 3840, 2160),
            MkvWriter.Audio("A_OPUS", opusHead, 48_000, 2, delayNs = 6_500_000, preRollNs = 80_000_000),
        ).use { w ->
            for (t in 0L until 12_000L step 20) {
                if (t % 40 == 0L) {
                    val length = if (t % 4_000 == 0L) 20_000 else 100 + (t % 200).toInt()
                    w.addVideo(t, key = t % 4_000 == 0L, data = ByteArray(length) { 7 }, length = length)
                    sent += Triple(1, t, length)
                }
                w.addAudio(t, ByteArray(60) { 9 }, 50)
                sent += Triple(2, t, 50)
            }
            w.finish(12_020)
        }
        val d = file.readBytes()
        val top = elements(d, 0, d.size)
        assertEquals(listOf(0x1A45DFA3L, 0x18538067L), top.map { it.id })
        val segment = top[1]
        val parts = elements(d, segment.body, segment.end)

        // The list at the start really points at each section.
        val seeks = elements(d, parts[0].body, parts[0].end).map { seek ->
            val (target, position) = elements(d, seek.body, seek.end)
            number(d, target) to number(d, position)
        }
        assertEquals(listOf(0x1549A966L, 0x1654AE6BL, 0x1C53BB6BL), seeks.map { it.first })
        for ((id, position) in seeks) assertEquals(segment.body + position, parts.first { it.id == id }.start.toLong())

        val info = elements(d, parts[1].body, parts[1].end).associateBy { it.id }
        assertEquals(12_020.0, ByteBuffer.wrap(d, info.getValue(0x4489).body, 8).double, 0.0)
        val title = info.getValue(0x7BA9)
        assertEquals("Tést", String(d, title.body, title.end - title.body))

        val tracks = elements(d, parts[2].body, parts[2].end).map { t -> elements(d, t.body, t.end).associateBy { it.id } }
        fun codec(t: Map<Long, Element>) = t.getValue(0x86).let { String(d, it.body, it.end - it.body) }
        assertEquals(listOf("V_VP9", "A_OPUS"), tracks.map(::codec))
        assertNull(tracks[0][0x63A2])
        assertArrayEquals(opusHead, tracks[1].getValue(0x63A2).let { d.copyOfRange(it.body, it.end) })
        assertEquals(6_500_000L, number(d, tracks[1].getValue(0x56AA)))

        val clusters = parts.filter { it.id == 0x1F43B675L }
        val read = mutableListOf<Triple<Int, Long, Int>>()
        for (c in clusters) {
            val children = elements(d, c.body, c.end)
            val time = number(d, children[0])
            for (b in children.drop(1)) {
                val relative = ByteBuffer.wrap(d, b.body + 1, 2).short
                read += Triple(d[b.body].toInt() and 0x7F, time + relative, b.end - b.body - 4)
            }
        }
        assertEquals(sent, read)

        // Every key picture can be jumped to, and its cluster is exactly there.
        val cues = parts.last()
        assertEquals(0x1C53BB6BL, cues.id)
        val points = elements(d, cues.body, cues.end).map { p ->
            val (time, where) = elements(d, p.body, p.end)
            number(d, time) to number(d, elements(d, where.body, where.end)[1])
        }
        assertEquals(listOf(0L, 4_000L, 8_000L), points.map { it.first })
        for ((_, position) in points) assertNotNull(clusters.firstOrNull { it.start.toLong() == segment.body + position })
    }

    // ---------------------------------------------------------------------------------- AVI

    private fun mp3(seconds: Int, rate: Int = 48_000): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(AudioConvert.id3v2("Title", "Artist"))
        val encoder = AudioConvert.Mp3Encoder(2, rate, 192)
        val pcm = ShortArray(rate * 2) { ((it / 2 % 100) * 100).toShort() }
        repeat(seconds) { encoder.encode(pcm, pcm.size, out) }
        encoder.finish(out)
        return out.toByteArray()
    }

    @Test
    fun `our own MP3 files are read frame by frame, without their title`() {
        for (rate in listOf(48_000, 44_100)) {
            val frames = Mp3Frames(mp3(3, rate).inputStream())
            var count = 0
            while (frames.next() > 0) count++
            assertEquals(Mp3Frames.Format(rate, 2, 192_000, 1152), frames.format)
            assertTrue("$count frames", count * 1152.0 / rate in 2.9..3.2)
        }
        assertThrows(IOException::class.java) { Mp3Frames(ByteArray(100) { 5 }.inputStream()).next() }
    }

    @Test
    fun `an AVI file has a right index and fills in missing pictures`() {
        val file = folder.newFile("a.avi")
        val frames = Mp3Frames(mp3(2).inputStream())
        assertTrue(frames.next() > 0)
        val sound = frames.format!!
        val video = ByteArray(500) { 3 }
        AviWriter(file, 1920, 1080, 40_000, sound).use { w ->
            w.addVideo(0, true, video, 301)
            w.addAudio(frames.frame, 100)
            w.addVideo(1, false, video, 200)
            w.addVideo(4, false, video, 200) // 2 and 3 are missing
            assertEquals(200_000L, w.videoUs)
            assertEquals(24_000L, w.audioUs)
            w.finish()
        }
        val d = file.readBytes()
        val b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN)
        fun tag(at: Int) = String(d, at, 4, Charsets.US_ASCII)
        assertEquals("RIFF", tag(0))
        assertEquals(d.size - 8, b.getInt(4))
        assertEquals("AVI ", tag(8))
        assertEquals("hdrl", tag(20))
        assertEquals("avih", tag(24))
        assertEquals(listOf(40_000, 5), listOf(b.getInt(32), b.getInt(48))) // time of a picture, pictures
        assertEquals(listOf(1920, 1080), listOf(b.getInt(64), b.getInt(68)))
        val movi = 12 + 8 + b.getInt(16) + 8
        assertEquals("movi", tag(movi))
        val index = movi + b.getInt(movi - 4)
        assertEquals("idx1", tag(index))
        val entries = (0 until b.getInt(index + 4) / 16).map { index + 8 + it * 16 }
        assertEquals(listOf("00dc", "01wb", "00dc", "00dc", "00dc", "00dc"), entries.map(::tag))
        assertEquals(listOf(301, 100, 200, 0, 0, 200), entries.map { b.getInt(it + 12) })
        for (e in entries) {
            val chunk = movi + b.getInt(e + 8)
            assertEquals(tag(e), tag(chunk))
            assertEquals(b.getInt(e + 12), b.getInt(chunk + 4))
        }
        assertEquals(d.size, index + 8 + entries.size * 16)
    }

    @Test
    fun `an AVI file that would be too big is refused`() {
        AviWriter(folder.newFile("b.avi"), 64, 64, 40_000, Mp3Frames.Format(48_000, 2, 192_000, 1152), maxBytes = 5_000).use { w ->
            w.addVideo(0, true, ByteArray(2_000), 2_000)
            w.addVideo(1, false, ByteArray(2_000), 2_000)
            assertThrows(AviWriter.TooBigException::class.java) { w.addVideo(2, false, ByteArray(2_000), 2_000) }
        }
    }

    @Test
    fun `the picture rate is exact although times are rounded, also with pictures missing`() {
        for (rate in listOf(24_000 / 1_001.0, 25.0, 30_000 / 1_001.0, 60_000 / 1_001.0)) {
            val exact = 1_000_000 / rate
            val all = (0 until 6_000).map { Math.round(it * exact / 1_000) * 1_000 }
            // Some pictures on their own, and 2 seconds in one go.
            val some = all.filterIndexed { i, _ -> i % 97 != 5 && i !in 3_000..3_047 }
            for (times in listOf(all, some)) {
                val found = VideoExport.exactFrameUs(times)!!
                // Less than one picture off at the very end.
                val drift = Math.abs(found - exact) * times.size / 1_000
                assertTrue("$rate a second: $drift ms off at the end", drift < exact / 1_000)
                // Every picture gets its own place, in order.
                val slots = times.map { Math.round(it / found) }
                assertEquals(slots, slots.distinct().sorted())
            }
        }
        assertNull(VideoExport.exactFrameUs(listOf(0L)))
        assertNull(VideoExport.exactFrameUs(listOf(0L, 10L, 20L)))
    }

    // -------------------------------------------------------------------------- H.264 and MOV

    @Test
    fun `H264 changes layout without losing anything`() {
        val annexB = byteArrayOf(0, 0, 0, 1, 0x67, 5, 0, 0, 3, 1, 0, 0, 1, 0x65, 9, 8, 0, 0, 0, 1, 0x41, 7)
        assertArrayEquals(
            byteArrayOf(0, 0, 0, 6, 0x67, 5, 0, 0, 3, 1, 0, 0, 0, 3, 0x65, 9, 8, 0, 0, 0, 2, 0x41, 7),
            H264Bytes.withLengths(annexB, annexB.size),
        )
        val sps = byteArrayOf(0, 0, 0, 1, 0x67, 0x64, 0, 0x28, 1)
        val pps = byteArrayOf(0, 0, 0, 1, 0x68, 2, 3)
        assertArrayEquals(
            byteArrayOf(1, 0x64, 0, 0x28, 0xFF.toByte(), 0xE1.toByte(), 0, 5, 0x67, 0x64, 0, 0x28, 1, 1, 0, 3, 0x68, 2, 3),
            H264Bytes.settings(sps, pps),
        )
        assertThrows(IOException::class.java) { H264Bytes.withLengths(ByteArray(20) { 4 }, 20) }
        assertThrows(IOException::class.java) { H264Bytes.settings(sps, sps) }
    }

    @Test
    fun `an MP4 file becomes a MOV file without moving anything`() {
        val file: File = folder.newFile("a.mov")
        val rest = ByteArray(50) { it.toByte() }
        file.writeBytes(ByteBuffer.allocate(24).putInt(24).put("ftypisom".toByteArray()).putInt(512).put("isomavc1".toByteArray().copyOf(8)).array().copyOf(24) + rest)
        val before = file.length()
        labelAsQuickTime(file)
        val d = file.readBytes()
        assertEquals(before, file.length())
        assertEquals("ftypqt  ", String(d, 4, 8, Charsets.US_ASCII))
        assertEquals("qt  qt  ", String(d, 16, 8, Charsets.US_ASCII))
        assertArrayEquals(rest, d.copyOfRange(24, d.size))
        val other = folder.newFile("b.mov").apply { writeBytes(ByteArray(64) { 1 }) }
        assertThrows(IOException::class.java) { labelAsQuickTime(other) }
    }
}
