package com.spotineil.core.player

/**
 * Shared hearing-protection state, written by the playback service from Settings and read by the
 * volume cap wrapper and the loud-listening guard (same pattern as [com.spotineil.core.player.local.KaraokeAudio]).
 */
object HearingProtection {
    /** Output level cap as a fraction 0..1; 1f = no cap. */
    @Volatile var capFraction: Float = 1f
}
