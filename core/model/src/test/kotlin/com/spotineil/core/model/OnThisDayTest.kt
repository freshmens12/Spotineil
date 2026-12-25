package com.spotineil.core.model

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Test
import org.junit.Assert.assertEquals

class OnThisDayTest {
    private val utc: ZoneId = ZoneOffset.UTC

    @Test fun normalDateGivesYearThenMonth() {
        val windows = onThisDayWindows(LocalDate.of(2026, 6, 15), utc)
        assertEquals(2, windows.size)
        // Same date last year (±1 day), then last month (±1 day).
        assertEquals(LocalDate.of(2025, 6, 14).atStartOfDay(utc).toInstant().toEpochMilli(), windows[0].startMs)
        assertEquals(LocalDate.of(2025, 6, 17).atStartOfDay(utc).toInstant().toEpochMilli(), windows[0].endMs)
        assertEquals(LocalDate.of(2026, 5, 14).atStartOfDay(utc).toInstant().toEpochMilli(), windows[1].startMs)
        assertEquals(LocalDate.of(2026, 5, 17).atStartOfDay(utc).toInstant().toEpochMilli(), windows[1].endMs)
    }

    @Test fun january31RollsBackToDecember() {
        val windows = onThisDayWindows(LocalDate.of(2026, 1, 31), utc)
        // minusMonths(1) of Jan 31 = Dec 31; minusYears(1) = Jan 31 2025.
        assertEquals(LocalDate.of(2025, 12, 30).atStartOfDay(utc).toInstant().toEpochMilli(), windows[1].startMs)
        assertEquals(LocalDate.of(2026, 1, 2).atStartOfDay(utc).toInstant().toEpochMilli(), windows[1].endMs)
    }

    @Test fun march31ClampsToFebruary28() {
        val windows = onThisDayWindows(LocalDate.of(2026, 3, 31), utc)
        // minusMonths(1) of Mar 31 = Feb 28 (not a leap year), ±1 day = Feb 27 .. Mar 2.
        assertEquals(LocalDate.of(2026, 2, 27).atStartOfDay(utc).toInstant().toEpochMilli(), windows[1].startMs)
        assertEquals(LocalDate.of(2026, 3, 2).atStartOfDay(utc).toInstant().toEpochMilli(), windows[1].endMs)
    }

    @Test fun leapDayGoesToFebruary28InNonLeapYear() {
        val windows = onThisDayWindows(LocalDate.of(2024, 2, 29), utc)
        // minusYears(1) of Feb 29 2024 = Feb 28 2023.
        assertEquals(LocalDate.of(2023, 2, 27).atStartOfDay(utc).toInstant().toEpochMilli(), windows[0].startMs)
        assertEquals(LocalDate.of(2023, 3, 2).atStartOfDay(utc).toInstant().toEpochMilli(), windows[0].endMs)
    }

    @Test fun windowIsThreeWholeDays() {
        val windows = onThisDayWindows(LocalDate.of(2026, 6, 15), utc)
        val threeDays = 3L * 24 * 60 * 60 * 1000
        windows.forEach { assertEquals(threeDays, it.endMs - it.startMs) }
    }
}
