package com.spotineil.core.player.video

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Made-up soundtracks (notes and drum hits at random times), so the right answer is known exactly. */
class SoundtrackAlignerTest {

    private val rate = 16_000

    private fun music(seconds: Int, seed: Long): FloatArray {
        val random = Random(seed)
        val out = FloatArray(seconds * rate)
        var at = 0.0
        while (at < seconds - 1) {
            val start = (at * rate).toInt()
            val hz = 80.0 * Math.pow(2.0, random.nextInt(60) / 12.0)
            val volume = 0.15f + random.nextFloat() * 0.35f
            val drum = random.nextInt(3) == 0
            for (i in 0 until rate / 2) {
                if (start + i >= out.size) break
                val fade = exp(-i / (rate * 0.12)).toFloat()
                val wave = if (drum) random.nextFloat() * 2 - 1 else sin(2 * PI * hz * i / rate).toFloat()
                out[start + i] += wave * fade * volume
            }
            at += 0.12 + random.nextDouble() * 0.45
        }
        return out
    }

    private fun outline(sound: FloatArray, volume: Float = 1f, noise: Float = 0f): FloatArray {
        val random = Random(99)
        val pcm = ShortArray(sound.size) {
            ((sound[it] * volume + (random.nextFloat() * 2 - 1) * noise) * 32767).toInt().coerceIn(-32768, 32767).toShort()
        }
        return SoundtrackOutline(rate, 1).apply { add(pcm, pcm.size) }.result()
    }

    private fun assertNear(expectedMs: Long, actualMs: Long, withinMs: Long = 60) =
        assertTrue("expected about $expectedMs but was $actualMs", abs(expectedMs - actualMs) <= withinMs)

    @Test
    fun `finds a long intro, even when the video is quieter and noisier`() {
        val song = music(90, seed = 1)
        val video = music(61, seed = 2) + song + music(5, seed = 3)
        val timeline = SoundtrackAligner.align(outline(song), outline(video, volume = 0.5f, noise = 0.003f))
        assertNotNull(timeline)
        assertEquals(1, timeline!!.parts.size)
        assertNear(61_000, timeline.videoTime(0))
        assertNear(106_000, timeline.videoTime(45_000))
    }

    @Test
    fun `the same recording isn't shifted`() {
        val song = music(60, seed = 4)
        assertNear(30_000, SoundtrackAligner.align(outline(song), outline(song))!!.videoTime(30_000), withinMs = 20)
    }

    @Test
    fun `a video that starts later in the song has a time before its start`() {
        val song = music(80, seed = 5)
        val timeline = SoundtrackAligner.align(outline(song), outline(song.copyOfRange(8 * rate, song.size)))!!
        assertNear(-8_000, timeline.videoTime(0))
        assertNear(32_000, timeline.videoTime(40_000))
    }

    @Test
    fun `follows a scene in the middle of the song`() {
        val song = music(120, seed = 6)
        val cut = 60 * rate
        val video = music(4, seed = 7) + song.copyOfRange(0, cut) + music(20, seed = 8) + song.copyOfRange(cut, song.size)
        val timeline = SoundtrackAligner.align(outline(song), outline(video))!!
        assertEquals(2, timeline.parts.size)
        assertNear(34_000, timeline.videoTime(30_000))
        assertNear(114_000, timeline.videoTime(90_000))
        assertNear(60_000, timeline.parts[1].songStartMs, withinMs = 1_000)
    }

    @Test
    fun `isn't confused by the same chorus again and again, and changes at the right moment`() {
        // Like a pop song: the very same chorus four times, and a scene that stops the song at 2:04.
        val chorus = music(20, seed = 20)
        val song = music(16, seed = 21) + chorus + music(16, seed = 22) + chorus + chorus + music(32, seed = 23) +
            chorus + music(20, seed = 24)
        val cut = 124 * rate
        val video = music(22, seed = 25) + song.copyOfRange(0, cut) + FloatArray((2.6 * rate).toInt()) +
            song.copyOfRange(cut, song.size) + music(30, seed = 26)
        val timeline = SoundtrackAligner.align(outline(song), outline(video, volume = 0.6f, noise = 0.002f))
        assertNotNull(timeline)
        assertEquals("$timeline", 2, timeline!!.parts.size)
        assertNear(22_000, timeline.videoTime(0))
        assertNear(22_000 + 119_000, timeline.videoTime(119_000))
        assertNear(24_600 + 129_000, timeline.videoTime(129_000))
        assertNear(124_000, timeline.parts[1].songStartMs, withinMs = 1_000)
    }

    @Test
    fun `a song that shares only one chorus with the video isn't a match`() {
        val chorus = music(20, seed = 30)
        val song = music(40, seed = 31) + chorus + music(60, seed = 32)
        val video = music(70, seed = 33) + chorus + music(50, seed = 34)
        assertNull(SoundtrackAligner.align(outline(song), outline(video)))
    }

    @Test
    fun `half a minute is enough to find where the video is, but only when it's clear`() {
        val song = music(120, seed = 40)
        val video = music(61, seed = 41) + song + music(20, seed = 42)
        // 0:40 to 1:16 of the song, and all of the video where that could be.
        val part = outline(song.copyOfRange(40 * rate, 76 * rate))
        val where = outline(video.copyOfRange(34 * rate, 163 * rate), volume = 0.6f, noise = 0.002f)
        val shift = SoundtrackAligner.quick(part, where)
        assertNotNull(shift)
        // 61 s of intro: the song's 0:40 is the video's 1:41, which is 67 s into that piece.
        assertNear(67_000, shift!! * 1000L / SoundtrackOutline.FRAMES_PER_SECOND)

        assertNull(SoundtrackAligner.quick(part, outline(music(129, seed = 43))))
        assertNull(SoundtrackAligner.quick(outline(song.copyOfRange(0, 15 * rate)), where))
        // The same music twice in the video: it could be either, so it doesn't choose.
        val twice = song.copyOfRange(40 * rate, 76 * rate)
        assertNull(SoundtrackAligner.quick(part, outline(music(5, seed = 44) + twice + music(5, seed = 45) + twice)))
    }

    @Test
    fun `gives nothing rather than a guess for another song or silence`() {
        assertNull(SoundtrackAligner.align(outline(music(90, seed = 9)), outline(music(120, seed = 10))))
        assertNull(SoundtrackAligner.align(outline(FloatArray(60 * rate)), outline(FloatArray(60 * rate))))
        assertNull(SoundtrackAligner.align(outline(music(5, seed = 11)), outline(music(60, seed = 12))))
    }

    @Test
    fun `the outline is the same for stereo in odd-sized pieces and another sample rate stays on time`() {
        val mono = ShortArray(rate * 3) { (sin(2 * PI * 440 * it / rate) * 8000 * ((it / 2000) % 2)).toInt().toShort() }
        val stereo = ShortArray(mono.size * 2) { mono[it / 2] }
        val whole = SoundtrackOutline(rate, 1).apply { add(mono, mono.size) }.result()
        val pieces = SoundtrackOutline(rate, 2).apply {
            var i = 0
            while (i < stereo.size) {
                val n = minOf(1_001, stereo.size - i)
                add(stereo.copyOfRange(i, i + n), n)
                i += n
            }
        }.result()
        assertEquals(whole.toList(), pieces.toList())
        // Exactly 50 frames for every second, so a long song doesn't slowly drift away.
        val long = SoundtrackOutline(44_100, 1).apply { add(ShortArray(44_100 * 10), 44_100 * 10) }.result()
        assertEquals(10 * SoundtrackOutline.FRAMES_PER_SECOND * SoundtrackOutline.BANDS, long.size)
    }
}
