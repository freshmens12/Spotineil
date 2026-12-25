package com.spotineil.core.player

/**
 * The next sleep timer choice for the Quick Settings tile:
 * Off → 15 min → 30 min → 60 min → End of track → Off.
 *
 * `null` means Off. "End of album", "After N songs" and End of track are active states the tile
 * does not cycle through: a tap turns them off. Minutes other than 15, 30 and 60 (picked in the
 * player's sleep sheet) count as Off, so the cycle starts again at 15 minutes. The minutes left
 * are rounded like the sleep sheet shows them, `((endsAtMs - now) / 60_000) + 1`.
 */
fun nextSleepTileOption(current: SleepTimerState, nowMs: Long = System.currentTimeMillis()): SleepTimerOption? {
    if (!current.isActive) return SleepTimerOption.Minutes(15)
    if (current.endOfTrack || current.endOfAlbum || current.songsLeft != null) return null
    val endsAt = current.endsAtMs ?: return SleepTimerOption.Minutes(15)
    val minutesLeft = (((endsAt - nowMs) / 60_000).coerceAtLeast(0) + 1).toInt()
    return when (minutesLeft) {
        15 -> SleepTimerOption.Minutes(30)
        30 -> SleepTimerOption.Minutes(60)
        60 -> SleepTimerOption.EndOfTrack
        else -> SleepTimerOption.Minutes(15)
    }
}
