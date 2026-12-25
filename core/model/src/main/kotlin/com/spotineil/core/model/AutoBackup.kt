package com.spotineil.core.model

/** When the automatic local-file backup should run next. Pure Kotlin, unit-tested. */
object AutoBackupPlan {
    val INTERVAL_CHOICES_DAYS = listOf(1, 7, 30)

    private const val MINUTE_MS = 60_000L
    private const val DAY_MS = 86_400_000L

    /** A run that has never happened, or one already past due, waits one minute (not at once). */
    fun nextRunAtMs(nowMs: Long, lastRunAtMs: Long, intervalDays: Int): Long {
        if (lastRunAtMs <= 0) return nowMs + MINUTE_MS
        val due = lastRunAtMs + intervalDays.coerceIn(1, 365) * DAY_MS
        return if (due <= nowMs) nowMs + MINUTE_MS else due
    }

    /** True when a run is owed: never done, or the interval since the last run has passed. */
    fun isDue(nowMs: Long, lastRunAtMs: Long, intervalDays: Int): Boolean {
        if (lastRunAtMs <= 0) return true
        return nowMs >= lastRunAtMs + intervalDays.coerceIn(1, 365) * DAY_MS
    }
}
