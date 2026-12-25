package com.spotineil.core.model

import java.time.LocalDate
import java.time.ZoneId

/** A time range [startMs, endMs) in epoch milliseconds. */
data class OnThisDayWindow(val startMs: Long, val endMs: Long)

/**
 * Two windows, in order: the same date last year, then the same date last month. Each is that
 * date plus one day before and after, from local midnight to local midnight (three whole days),
 * so a listen at 23:50 still matches.
 */
fun onThisDayWindows(
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): List<OnThisDayWindow> {
    fun window(date: LocalDate) = OnThisDayWindow(
        startMs = date.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        endMs = date.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli(),
    )
    return listOf(window(today.minusYears(1)), window(today.minusMonths(1)))
}
