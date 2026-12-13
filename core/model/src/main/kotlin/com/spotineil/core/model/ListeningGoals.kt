package com.spotineil.core.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Goal streaks worked out from the minutes listened per day. */
data class GoalStreaks(
    /** Consecutive days (ending today, or yesterday while today is still open) meeting the goal. */
    val current: Int,
    /** The longest run of goal-meeting days anywhere in the counted period. */
    val longest: Int,
    /** Days this week (Monday..today) that met the daily goal. */
    val metThisWeek: Int,
)

/**
 * Pure streak math over [minutesByDay] (only days with listening need entries; missing days
 * count as zero). [today] not meeting the goal yet does not break the current streak — it
 * measures back from yesterday instead.
 */
fun goalStreaks(minutesByDay: Map<LocalDate, Long>, dailyGoalMinutes: Int, today: LocalDate): GoalStreaks {
    fun met(day: LocalDate): Boolean = (minutesByDay[day] ?: 0L) >= dailyGoalMinutes
    if (dailyGoalMinutes <= 0) return GoalStreaks(0, 0, 0)

    var current = 0
    var cursor = if (met(today)) today else today.minusDays(1)
    while (met(cursor)) {
        current++
        cursor = cursor.minusDays(1)
    }

    var longest = 0
    var run = 0
    var day = minutesByDay.keys.minOrNull() ?: return GoalStreaks(0, 0, metThisWeek(minutesByDay, dailyGoalMinutes, today))
    val last = today
    while (!day.isAfter(last)) {
        if (met(day)) {
            run++
            if (run > longest) longest = run
        } else {
            run = 0
        }
        day = day.plusDays(1)
    }
    return GoalStreaks(current, longest, metThisWeek(minutesByDay, dailyGoalMinutes, today))
}

private fun metThisWeek(minutesByDay: Map<LocalDate, Long>, dailyGoalMinutes: Int, today: LocalDate): Int {
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    var count = 0
    var day = monday
    while (!day.isAfter(today)) {
        if ((minutesByDay[day] ?: 0L) >= dailyGoalMinutes) count++
        day = day.plusDays(1)
    }
    return count
}
