package com.spotineil.core.model

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class AutoBackupPlanTest {

    private val now = 2_000_000_000_000L
    private val day = 86_400_000L
    private val minute = 60_000L

    @Test
    fun neverDoneIsDueInOneMinute() {
        assertEquals(now + minute, AutoBackupPlan.nextRunAtMs(now, 0L, 7))
        assertEquals(now + minute, AutoBackupPlan.nextRunAtMs(now, -5L, 7))
        assertTrue(AutoBackupPlan.isDue(now, 0L, 7))
    }

    @Test
    fun afterARunNextIsLastPlusInterval() {
        val last = now - 60_000L
        assertEquals(last + 7 * day, AutoBackupPlan.nextRunAtMs(now, last, 7))
        assertEquals(last + day, AutoBackupPlan.nextRunAtMs(now, last, 1))
        assertEquals(last + 30 * day, AutoBackupPlan.nextRunAtMs(now, last, 30))
    }

    @Test
    fun pastDueRunsAgainInOneMinute() {
        val last = now - 10 * day
        assertEquals(now + minute, AutoBackupPlan.nextRunAtMs(now, last, 7))
    }

    @Test
    fun isDueBeforeAndAfter() {
        val last = now - 7 * day
        assertFalse(AutoBackupPlan.isDue(last + 7 * day - 1, last, 7))
        assertTrue(AutoBackupPlan.isDue(last + 7 * day, last, 7))
        assertTrue(AutoBackupPlan.isDue(last + 8 * day, last, 7))
    }

    @Test
    fun intervalIsClamped() {
        val last = now - 60_000L
        assertEquals(last + day, AutoBackupPlan.nextRunAtMs(now, last, 0))
        assertEquals(last + 365 * day, AutoBackupPlan.nextRunAtMs(now, last, 999))
        assertEquals(listOf(1, 7, 30), AutoBackupPlan.INTERVAL_CHOICES_DAYS)
    }
}
