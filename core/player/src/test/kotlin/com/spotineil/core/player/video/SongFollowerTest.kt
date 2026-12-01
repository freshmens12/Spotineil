package com.spotineil.core.player.video

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A music video must look smooth, and still stay with its song. */
class SongFollowerTest {

    /** A song that plays perfectly evenly but reports its position with [jitter], and a picture that follows it. */
    private class Show(private val jitter: Int, startOff: Int, private val pictureRate: Double = 1.0) {
        private val random = Random(3)
        private val clock = SmoothClock()
        val follower = SongFollower()
        var now = 0L
        var song = 60_000.0
        var picture = song - startOff
        var changes = 0
        var holds = 0
        var jumps = 0
        private var speed = 1f

        /** How far the picture really is behind the music. */
        val off get() = song - picture

        fun run(seconds: Int, each: (Show) -> Unit = {}) = repeat(seconds * 5) {
            val target = clock.update(now, (song + random.nextInt(-jitter, jitter + 1)).toLong(), 1f, true)
            var moving = true
            when (val step = follower.next(now, (target - picture).toLong())) {
                is SongFollower.Step.Play -> {
                    if (step.speed != speed) changes++
                    speed = step.speed
                }
                SongFollower.Step.Hold -> { holds++; moving = false }
                SongFollower.Step.Jump -> {
                    jumps++
                    picture = target + 200.0
                    follower.onLanded(now)
                }
            }
            now += 200
            song += 200
            if (moving) picture += 200 * speed * pictureRate
            each(this)
        }
    }

    @Test
    fun `an uneven clock doesn't make the picture uneven`() {
        // As uneven as measured on a slow emulator; a phone is far better.
        for (jitter in listOf(10, 50, 110, 170)) {
            val show = Show(jitter, startOff = 0)
            show.run(120)
            assertTrue("$jitter ms: ${show.changes} changes in 2 minutes", show.changes <= 4)
            assertEquals(0, show.holds)
            assertEquals(0, show.jumps)
            assertTrue("off by ${show.off}", abs(show.off) < 130)
        }
    }

    @Test
    fun `a small difference is corrected once, at one steady speed`() {
        for (start in listOf(200, -200)) {
            val show = Show(jitter = 40, startOff = start)
            show.run(20)
            assertTrue("off by ${show.off}", abs(show.off) < 60)
            assertEquals("$start ms", 2, show.changes) // to the steady speed, and back to normal
            assertEquals(0, show.jumps)
            assertEquals(0, show.holds)
        }
    }

    @Test
    fun `a picture that is a little too slow is kept close`() {
        // 0.1% slower is much more than real clocks differ.
        val show = Show(jitter = 30, startOff = 0, pictureRate = 0.999)
        show.run(300) { assertTrue("off by ${it.off}", abs(it.off) < 170) }
        assertEquals(0, show.jumps)
        assertTrue("${show.changes} changes in 5 minutes", show.changes <= 12)
    }

    @Test
    fun `far behind it jumps once and waits for the music where it landed`() {
        val show = Show(jitter = 40, startOff = 3_000)
        show.run(10)
        assertEquals(1, show.jumps)
        assertTrue("held ${show.holds} times", show.holds in 1..3)
        assertTrue("off by ${show.off}", abs(show.off) < 100)
    }

    @Test
    fun `after the song is moved, the picture goes there`() {
        val show = Show(jitter = 40, startOff = 0)
        show.run(10)
        show.song += 45_000
        show.run(5)
        assertTrue(show.jumps in 1..2)
        assertTrue("off by ${show.off}", abs(show.off) < 150)
        show.song -= 30_000
        show.run(5)
        assertTrue("off by ${show.off}", abs(show.off) < 150)
    }

    @Test
    fun `one hiccup of the clock is ignored, a real move isn't`() {
        val clock = SmoothClock()
        clock.update(0, 10_000, 1f, true)
        assertEquals(10_200.0, clock.update(200, 10_200, 1f, true).toDouble(), 1.0)
        assertEquals(10_400.0, clock.update(400, 10_900, 1f, true).toDouble(), 1.0) // 500 ms too far, once
        assertEquals(10_600.0, clock.update(600, 10_600, 1f, true).toDouble(), 1.0)
        clock.update(800, 11_800, 1f, true)
        assertEquals(12_000.0, clock.update(1_000, 12_000, 1f, true).toDouble(), 1.0) // really moved by a second
        assertEquals(70_000, clock.update(1_200, 70_000, 1f, true)) // moved far: at once
    }

    @Test
    fun `a paused song is followed exactly, and so is its speed`() {
        val clock = SmoothClock()
        clock.update(0, 10_000, 1f, true)
        assertEquals(10_120, clock.update(200, 10_120, 1f, false))
        assertEquals(10_120, clock.update(5_000, 10_120, 1f, false))
        assertEquals(10_120, clock.update(5_200, 10_120, 1f, true))
        assertEquals(10_420, clock.update(5_400, 10_420, 1.5f, true))
    }

    // ------------------------------------------------------------------- when it isn't smooth

    @Test
    fun `a phone that skips many pictures needs a smaller video`() {
        val watch = SmoothWatch()
        var rough = false
        for (i in 0..60) rough = watch.skipsTooMany(i * 200L, shown = i * 4, skipped = i)
        assertTrue(rough)
    }

    @Test
    fun `a few skipped pictures are fine`() {
        val watch = SmoothWatch()
        for (i in 0..600) assertFalse(watch.skipsTooMany(i * 200L, shown = i * 5, skipped = i / 10))
        // So is one bad moment (opening a menu, another app starting).
        val other = SmoothWatch()
        for (i in 0..19) other.skipsTooMany(i * 200L, i * 5, 0)
        for (i in 20..39) assertFalse(other.skipsTooMany(i * 200L, 100 + i, i * 3))
        for (i in 40..200) assertFalse(other.skipsTooMany(i * 200L, 200 + i * 5, 120))
    }

    @Test
    fun `stopping to load twice in a minute needs a smaller video, once doesn't`() {
        val watch = SmoothWatch()
        watch.onStopped(1_000)
        assertFalse(watch.isLoadingTooSlow(2_000))
        watch.onPlaying()
        watch.onStopped(90_000)
        assertFalse(watch.isLoadingTooSlow(91_000))
        watch.onPlaying()
        watch.onStopped(120_000)
        assertTrue(watch.isLoadingTooSlow(120_000))
    }

    @Test
    fun `one long stop is enough, a short one isn't`() {
        val watch = SmoothWatch()
        watch.onStopped(1_000)
        assertFalse(watch.isLoadingTooSlow(3_400))
        assertTrue(watch.isLoadingTooSlow(3_500))
        val short = SmoothWatch()
        short.onStopped(1_000)
        short.onPlaying()
        assertFalse(short.isLoadingTooSlow(60_000))
    }
}
