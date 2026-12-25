package com.spotineil.core.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AbRepeatTest {

    @Test
    fun `tap cycle off to a to b to off`() {
        val s1 = nextAbRepeatOnTap(AbRepeatState(), 10_000L)
        assertEquals(AbRepeatState(aMs = 10_000L, bMs = null), s1)
        assertEquals(AbStep.SetB, s1.step())
        val s2 = nextAbRepeatOnTap(s1, 20_000L)
        assertEquals(AbRepeatState(aMs = 10_000L, bMs = 20_000L), s2)
        assertTrue(s2.isLooping)
        assertEquals(AbStep.On, s2.step())
        val s3 = nextAbRepeatOnTap(s2, 25_000L)
        assertEquals(AbRepeatState(), s3)
        assertEquals(AbStep.SetA, s3.step())
    }

    @Test
    fun `b too close to a moves a instead`() {
        val s1 = nextAbRepeatOnTap(AbRepeatState(), 10_000L)
        val s2 = nextAbRepeatOnTap(s1, 10_500L)
        assertEquals(AbRepeatState(aMs = 10_500L, bMs = null), s2)
        assertFalse(s2.isLooping)
    }

    @Test
    fun `is looping only when b is after a`() {
        assertFalse(AbRepeatState(aMs = 5_000L, bMs = 5_000L).isLooping)
        assertFalse(AbRepeatState(aMs = 5_000L, bMs = null).isLooping)
        assertTrue(AbRepeatState(aMs = 5_000L, bMs = 6_000L).isLooping)
    }

    @Test
    fun `loops at and after b only`() {
        val state = AbRepeatState(aMs = 10_000L, bMs = 20_000L)
        assertFalse(shouldLoopBack(state, 19_999L))
        assertTrue(shouldLoopBack(state, 20_000L))
        assertTrue(shouldLoopBack(state, 20_500L))
    }
}
