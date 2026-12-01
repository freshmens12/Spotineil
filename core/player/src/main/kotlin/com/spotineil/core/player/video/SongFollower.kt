package com.spotineil.core.player.video

import kotlin.math.abs
import kotlin.math.sign

/**
 * The song's position without its jitter. The player reports it in small uneven steps (it depends
 * on when the phone's sound hardware last answered), but music itself moves perfectly evenly.
 */
class SmoothClock {
    private var position = 0.0
    private var at = -1L
    private var wasPlaying = false
    private var farOff = 0

    fun update(nowMs: Long, positionMs: Long, speed: Float, playing: Boolean): Long {
        val expected = position + (nowMs - at) * speed
        val error = positionMs - expected
        farOff = if (abs(error) > MOVED_MS) farOff + 1 else 0
        // Once far off can be a hiccup; twice in a row, the song really was moved. While paused
        // there is no jitter, so then what it says is exact.
        val moved = farOff >= 2 || abs(error) > SURELY_MOVED_MS
        position = when {
            at < 0 || !playing || !wasPlaying || moved -> positionMs.toDouble()
            farOff > 0 -> expected
            else -> expected + error * GAIN
        }
        if (moved) farOff = 0
        at = nowMs
        wasPlaying = playing
        return position.toLong()
    }

    private companion object {
        const val GAIN = 0.1
        const val MOVED_MS = 300
        const val SURELY_MOVED_MS = 2_000
    }
}

/**
 * Decides what a music video's picture does to stay with its song. Every change of speed is
 * visible as a little unevenness, so it plays at the normal speed for as long as it is close enough
 * (nobody sees a difference of a few hundredths of a second), and corrects with one steady speed.
 */
class SongFollower {

    sealed interface Step {
        /** Play at this speed (a part of the song's own). */
        data class Play(val speed: Float) : Step

        /** The picture is ahead: hold it until the music is there. */
        data object Hold : Step

        /** The picture is too far off: jump. */
        data object Jump : Step
    }

    private var correction = 0f
    private var outside = 0
    private var landedAt = Long.MIN_VALUE / 2

    /** A jump (or the first picture) has just arrived on screen. */
    fun onLanded(nowMs: Long) {
        landedAt = nowMs
        correction = 0f
        outside = 0
    }

    /** [offMs] is how far the picture is behind the song (negative: ahead). */
    fun next(nowMs: Long, offMs: Long): Step {
        val off = offMs.toInt()
        val justLanded = nowMs - landedAt < LANDING_MS
        when {
            // Jumps aim ahead on purpose. The picture has only just appeared, so nobody sees it wait.
            off < (if (justLanded) -LANDED_AHEAD_MS else -HOLD_MS) -> if (off > -MOST_HOLD_MS) return Step.Hold.also { correction = 0f }
        }
        if (abs(off) > JUMP_MS) {
            // Let the clock settle first: jumping again and again is worse than being late.
            if (!justLanded) return Step.Jump.also { correction = 0f }
            return Step.Play(1f)
        }
        if (correction == 0f) {
            outside = if (abs(off) > START_MS) outside + 1 else 0
            if (outside >= START_CHECKS) correction = off.sign * if (abs(off) > FAR_MS) FAST else SLOW
        } else if (abs(off) < STOP_MS || off.sign.toFloat() != sign(correction)) {
            correction = 0f
            outside = 0
        } else if (abs(off) > FAR_MS) {
            correction = off.sign * FAST
        }
        return Step.Play(1f + correction)
    }

    private companion object {
        const val START_MS = 80
        const val START_CHECKS = 4
        const val STOP_MS = 15
        const val FAR_MS = 250
        const val SLOW = 0.04f
        const val FAST = 0.10f
        const val JUMP_MS = 900
        const val HOLD_MS = 400
        const val MOST_HOLD_MS = 5_000
        const val LANDING_MS = 1_200L
        const val LANDED_AHEAD_MS = 80
    }
}

/**
 * Notices when a video can't be played smoothly in its size, so a smaller one can take over: the
 * phone is too slow for it (pictures are skipped) or the internet is (it keeps stopping to load).
 */
class SmoothWatch {
    private var windowStart = -1L
    private var shownAtStart = 0
    private var skippedAtStart = 0
    private var badWindows = 0
    private val stops = ArrayDeque<Long>()
    private var stoppedAt = -1L

    /** It had to stop to load, though nothing jumped. */
    fun onStopped(nowMs: Long) {
        stoppedAt = nowMs
        stops.addLast(nowMs)
        while (stops.isNotEmpty() && nowMs - stops.first() > STOPS_WITHIN_MS) stops.removeFirst()
    }

    /** It plays again (or something else stopped it). */
    fun onPlaying() {
        stoppedAt = -1L
    }

    /** It keeps stopping to load, or has been doing so for too long. */
    fun isLoadingTooSlow(nowMs: Long): Boolean =
        stops.size >= MOST_STOPS || (stoppedAt >= 0 && nowMs - stoppedAt >= LONG_STOP_MS)

    /** Something else explains skipped pictures now (a jump, a pause): start counting again. */
    fun restart() {
        windowStart = -1L
    }

    /** Whether the phone skips too many pictures. Called regularly while it plays, with the numbers so far. */
    fun skipsTooMany(nowMs: Long, shown: Int, skipped: Int): Boolean {
        if (windowStart < 0 || shown < shownAtStart || skipped < skippedAtStart) {
            windowStart = nowMs
            shownAtStart = shown
            skippedAtStart = skipped
        } else if (nowMs - windowStart >= WINDOW_MS) {
            val newShown = shown - shownAtStart
            val newSkipped = skipped - skippedAtStart
            badWindows = if (newSkipped > (newShown + newSkipped) * MOST_SKIPPED) badWindows + 1 else 0
            windowStart = nowMs
            shownAtStart = shown
            skippedAtStart = skipped
        }
        return badWindows >= BAD_WINDOWS
    }

    private companion object {
        const val WINDOW_MS = 4_000L
        /** One short hiccup can fall into two of them. */
        const val BAD_WINDOWS = 3
        const val MOST_SKIPPED = 0.12f
        const val MOST_STOPS = 2
        const val LONG_STOP_MS = 2_500L
        const val STOPS_WITHIN_MS = 60_000L
    }
}
