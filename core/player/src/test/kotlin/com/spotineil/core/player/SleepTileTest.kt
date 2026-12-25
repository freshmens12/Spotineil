package com.spotineil.core.player

import org.junit.Assert.assertEquals
import org.junit.Test

/** The Quick Settings sleep timer tile's Off → 15 → 30 → 60 → End of track → Off cycle. */
class SleepTileTest {

    private val now = 1_000_000_000L

    @Test
    fun `off goes to 15 minutes`() {
        assertEquals(SleepTimerOption.Minutes(15), nextSleepTileOption(SleepTimerState(), now))
    }

    @Test
    fun `minutes count up through the cycle`() {
        val fifteen = SleepTimerState(endsAtMs = now + 14 * 60_000L + 30_000L)
        val thirty = SleepTimerState(endsAtMs = now + 29 * 60_000L + 30_000L)
        val sixty = SleepTimerState(endsAtMs = now + 59 * 60_000L + 30_000L)
        assertEquals(SleepTimerOption.Minutes(30), nextSleepTileOption(fifteen, now))
        assertEquals(SleepTimerOption.Minutes(60), nextSleepTileOption(thirty, now))
        assertEquals(SleepTimerOption.EndOfTrack, nextSleepTileOption(sixty, now))
    }

    @Test
    fun `end of track goes back to off`() {
        assertEquals(null, nextSleepTileOption(SleepTimerState(endOfTrack = true), now))
    }

    @Test
    fun `end of album and after songs go back to off`() {
        assertEquals(null, nextSleepTileOption(SleepTimerState(endOfAlbum = true), now))
        assertEquals(null, nextSleepTileOption(SleepTimerState(songsLeft = 3), now))
        assertEquals(null, nextSleepTileOption(SleepTimerState(songsLeft = 1), now))
    }

    @Test
    fun `new sleep states count as active`() {
        assertEquals(true, SleepTimerState(endOfAlbum = true).isActive)
        assertEquals(true, SleepTimerState(songsLeft = 2).isActive)
        assertEquals(false, SleepTimerState().isActive)
    }

    @Test
    fun `other minutes from the sheet start again at 15`() {
        val five = SleepTimerState(endsAtMs = now + 4 * 60_000L + 30_000L)
        val fortyFive = SleepTimerState(endsAtMs = now + 44 * 60_000L + 30_000L)
        assertEquals(SleepTimerOption.Minutes(15), nextSleepTileOption(five, now))
        assertEquals(SleepTimerOption.Minutes(15), nextSleepTileOption(fortyFive, now))
    }

    @Test
    fun `a 15 minute timer just set goes to 30`() {
        val justSet = SleepTimerState(endsAtMs = now + 15 * 60_000L - 1)
        assertEquals(SleepTimerOption.Minutes(30), nextSleepTileOption(justSet, now))
    }
}
