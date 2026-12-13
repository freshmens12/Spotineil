package com.spotineil.core.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ListeningGoalsTest {

    private val today = LocalDate.of(2026, 12, 13) // a Sunday

    @Test
    fun `streak counts back from today when today already met`() {
        val days = mapOf(
            today.minusDays(2) to 70L,
            today.minusDays(1) to 61L,
            today to 90L,
        )
        val streaks = goalStreaks(days, 60, today)
        assertEquals(3, streaks.current)
        assertEquals(3, streaks.longest)
    }

    @Test
    fun `today not met yet does not break the streak`() {
        val days = mapOf(
            today.minusDays(2) to 70L,
            today.minusDays(1) to 61L,
            today to 10L,
        )
        assertEquals(2, goalStreaks(days, 60, today).current)
    }

    @Test
    fun `a missed day breaks the current streak but not the longest`() {
        val days = mapOf(
            today.minusDays(5) to 80L,
            today.minusDays(4) to 80L,
            today.minusDays(3) to 80L,
            today.minusDays(1) to 80L,
        )
        val streaks = goalStreaks(days, 60, today)
        assertEquals(1, streaks.current)
        assertEquals(3, streaks.longest)
    }

    @Test
    fun `days met this week counts from Monday`() {
        // 2026-12-13 is a Sunday; its Monday is 2026-12-07.
        val days = mapOf(
            LocalDate.of(2026, 12, 6) to 100L, // previous Sunday: last week, not counted
            LocalDate.of(2026, 12, 7) to 100L,
            LocalDate.of(2026, 12, 9) to 100L,
            today to 100L,
        )
        assertEquals(3, goalStreaks(days, 60, today).metThisWeek)
    }

    @Test
    fun `no days means no streaks`() {
        val streaks = goalStreaks(emptyMap(), 60, today)
        assertEquals(GoalStreaks(0, 0, 0), streaks)
    }
}
