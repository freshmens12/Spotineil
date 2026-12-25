package com.spotineil.core.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HearingGuardTest {

    /** Feeds ticks every 5 s, like the controller loop. Returns the state after [ms] of ticks. */
    private fun feed(
        start: HearingGuardState,
        startMs: Long,
        endMs: Long,
        playing: Boolean = true,
        level: Float = 0.9f,
        stepMs: Long = 5_000L,
        onWarn: () -> Unit = {},
    ): HearingGuardState {
        var state = start
        var t = startMs
        while (t <= endMs) {
            state = advanceHearingGuard(state, t, playing, level)
            if (state.shouldWarn) onWarn()
            t += stepMs
        }
        return state
    }

    @Test
    fun `stays silent below the loud level`() {
        var warned = false
        val end = feed(HearingGuardState(), 1_000_000L, 1_000_000L + 2 * 3_600_000L, level = 0.79f) { warned = true }
        assertFalse(warned)
        assertTrue(end.loudMs < HEARING_WARN_AFTER_MS)
    }

    @Test
    fun `warns after an hour of loud listening`() {
        var warned = 0
        feed(HearingGuardState(), 1_000_000L, 1_000_000L + HEARING_WARN_AFTER_MS + 10_000L) { warned++ }
        assertTrue(warned >= 1)
    }

    @Test
    fun `does not warn again in the same hour`() {
        var warned = 0
        var state = HearingGuardState()
        var t = 1_000_000L
        val end1 = t + 60 * 60_000L + 10_000L
        while (t <= end1) {
            state = advanceHearingGuard(state, t, true, 0.9f)
            if (state.shouldWarn) warned++
            t += 5_000L
        }
        assertTrue(warned >= 1)
        // Continue loud for 55 more minutes: no new warning yet.
        var warnedAgain = 0
        val end2 = t + 55 * 60_000L
        while (t <= end2) {
            state = advanceHearingGuard(state, t, true, 0.9f)
            if (state.shouldWarn) warnedAgain++
            t += 5_000L
        }
        assertFalse(warnedAgain > 0)
    }

    @Test
    fun `resets after 30 quiet minutes`() {
        var t = 1_000_000L
        var state = HearingGuardState()
        // 20 loud minutes.
        while (t <= 1_000_000L + 20 * 60_000L) {
            state = advanceHearingGuard(state, t, true, 0.9f)
            t += 5_000L
        }
        assertTrue(state.loudMs > 19 * 60_000L)
        // 30 quiet minutes: loud time resets.
        val quietEnd = t + HEARING_RESET_AFTER_SILENCE_MS
        while (t <= quietEnd) {
            state = advanceHearingGuard(state, t, false, 0f)
            t += 5_000L
        }
        assertTrue(state.loudMs == 0L)
    }

    @Test
    fun `ignores a 30 second gap between ticks`() {
        var state = advanceHearingGuard(HearingGuardState(), 1_000_000L, true, 0.9f)
        // 30 s gap is clamped to 10 s per tick.
        state = advanceHearingGuard(state, 1_000_000L + 30_000L, true, 0.9f)
        assertTrue(state.loudMs <= 10_000L)
    }

    @Test
    fun `warns again after another loud hour`() {
        var warned = 0
        val start = 1_000_000L
        feed(HearingGuardState(), start, start + 2 * HEARING_WARN_AFTER_MS + 10_000L) { warned++ }
        assertTrue(warned >= 2)
    }
}
