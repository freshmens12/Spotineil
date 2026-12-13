package com.spotineil.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FloatingLayoutTest {

    private val boundsW = 400f
    private val boundsH = 800f

    @Test
    fun noOverlapStaysPut() {
        val moved = FloatRect(left = 10f, top = 10f, width = 50f, height = 50f)
        val fixed = FloatRect(left = 300f, top = 700f, width = 56f, height = 56f)
        assertEquals(moved, resolveFloatingOverlap(moved, fixed, boundsW, boundsH))
    }

    @Test
    fun touchingEdgesDoNotCountAsOverlap() {
        val moved = FloatRect(left = 0f, top = 0f, width = 50f, height = 50f)
        val fixed = FloatRect(left = 50f, top = 0f, width = 50f, height = 50f)
        assertFalse(moved.overlaps(fixed))
        assertEquals(moved, resolveFloatingOverlap(moved, fixed, boundsW, boundsH))
    }

    @Test
    fun smallOverlapMovesByTheSmallestShift() {
        // Overlaps the fixed widget by 10px on the left edge and 50px top/bottom: the
        // smallest escape is to the left.
        val moved = FloatRect(left = 90f, top = 100f, width = 50f, height = 50f)
        val fixed = FloatRect(left = 130f, top = 100f, width = 56f, height = 56f)
        val resolved = resolveFloatingOverlap(moved, fixed, boundsW, boundsH)
        assertEquals(80f, resolved.left, 0f)
        assertEquals(100f, resolved.top, 0f)
        assertFalse(resolved.overlaps(fixed))
    }

    @Test
    fun cornerOverlapEscapesInsideBounds() {
        // Dropped right on top of a widget in the corner: the only legal escapes are left/up.
        val moved = FloatRect(left = 344f, top = 744f, width = 56f, height = 56f)
        val fixed = FloatRect(left = 344f, top = 744f, width = 56f, height = 56f)
        val resolved = resolveFloatingOverlap(moved, fixed, boundsW, boundsH)
        assertFalse(resolved.overlaps(fixed))
        assertEquals(344f - 56f, resolved.left, 0f)
        assertEquals(744f, resolved.top, 0f)
    }

    @Test
    fun outOfBoundsIsClampedEvenWithoutOverlap() {
        val moved = FloatRect(left = 390f, top = 790f, width = 50f, height = 50f)
        val resolved = resolveFloatingOverlap(moved, null, boundsW, boundsH)
        assertEquals(350f, resolved.left, 0f)
        assertEquals(750f, resolved.top, 0f)
    }

    @Test
    fun wideBarAboveMicEscapesUpward() {
        // A full-width bar dropped onto the mic: left/right escapes fall off-screen or are
        // huge, so it should land just above the mic.
        val moved = FloatRect(left = 12f, top = 700f, width = 376f, height = 60f)
        val fixed = FloatRect(left = 330f, top = 710f, width = 56f, height = 56f)
        val resolved = resolveFloatingOverlap(moved, fixed, boundsW, boundsH)
        assertFalse(resolved.overlaps(fixed))
        assertEquals(12f, resolved.left, 0f)
        assertEquals(650f, resolved.top, 0f)
    }
}
