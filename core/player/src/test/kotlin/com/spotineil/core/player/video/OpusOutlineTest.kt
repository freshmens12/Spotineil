package com.spotineil.core.player.video

import io.github.jaredmdobson.concentus.OpusApplication
import io.github.jaredmdobson.concentus.OpusEncoder
import java.io.IOException
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OpusOutlineTest {

    private val rate = 48_000

    /** Stereo notes at random times, as 16-bit sound. */
    private fun music(seconds: Int, seed: Long): ShortArray {
        val random = Random(seed)
        val mix = FloatArray(seconds * rate)
        var at = 0.0
        while (at < seconds - 1) {
            val start = (at * rate).toInt()
            val hz = 80.0 * Math.pow(2.0, random.nextInt(60) / 12.0)
            val volume = 0.15f + random.nextFloat() * 0.3f
            for (i in 0 until rate / 2) {
                if (start + i >= mix.size) break
                mix[start + i] += (sin(2 * PI * hz * i / rate) * exp(-i / (rate * 0.12))).toFloat() * volume
            }
            at += 0.12 + random.nextDouble() * 0.45
        }
        return ShortArray(mix.size * 2) { (mix[it / 2] * 32767).toInt().coerceIn(-32768, 32767).toShort() }
    }

    /** Real Opus packets of 20 ms, like YouTube's. */
    private fun encode(pcm: ShortArray): List<ByteArray> {
        val encoder = OpusEncoder(rate, 2, OpusApplication.OPUS_APPLICATION_AUDIO).apply { setBitrate(128_000) }
        val frame = rate / 50
        val out = ByteArray(4_000)
        return (0 until pcm.size / (frame * 2)).map { i ->
            out.copyOf(encoder.encode(pcm, i * frame * 2, frame, out, 0, out.size))
        }
    }

    private fun outline(packets: List<ByteArray>) = OpusOutline().apply { packets.forEach { add(it, it.size) } }.result()

    @Test
    fun `real Opus sound keeps its time and lines up`() {
        val song = music(60, seed = 1)
        val video = music(20, seed = 2) + song + music(5, seed = 3)
        val songPackets = encode(song)
        val videoPackets = encode(video)
        val songOutline = outline(songPackets)
        assertEquals(60 * SoundtrackOutline.FRAMES_PER_SECOND * SoundtrackOutline.BANDS, songOutline.size)

        val timeline = SoundtrackAligner.align(songOutline, outline(videoPackets))!!
        assertTrue("was $timeline", abs(timeline.videoTime(30_000) - 50_000) <= 60)
        assertEquals(1, timeline.parts.size)

        // Also when one of the two had to be read by Android's decoder (full quality, stereo).
        val full = SoundtrackOutline(rate, 2).apply { add(video, video.size) }.result()
        assertTrue(abs(SoundtrackAligner.align(songOutline, full)!!.videoTime(30_000) - 50_000) <= 80)
    }

    @Test
    fun `a whole song is read quickly`() {
        val packets = encode(music(20, seed = 4))
        outline(packets) // warm up
        val started = System.nanoTime()
        repeat(10) { outline(packets) } // 200 seconds of sound
        val ms = (System.nanoTime() - started) / 1_000_000
        println("OPUS 200 s of sound read in $ms ms")
        assertTrue("200 s of sound took $ms ms", ms < 20_000)
    }

    @Test
    fun `damaged sound is reported, not turned into nonsense`() {
        assertThrows(IOException::class.java) { OpusOutline().add(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()), 3) }
    }
}
