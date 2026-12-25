package com.spotineil.core.player

/** Pure loud-listening tracking for the hearing warning (no Android calls). */
data class HearingGuardState(
    val loudMs: Long = 0L,
    val lastTickAtMs: Long = 0L,
    val warnedAtMs: Long = 0L,
    val quietSinceMs: Long = 0L,
    /** True on the tick where the warning just fired; the caller clears it by moving on. */
    val warnedNow: Boolean = false,
) {
    val shouldWarn: Boolean get() = warnedNow
}

const val HEARING_LOUD_LEVEL = 0.8f
const val HEARING_WARN_AFTER_MS = 60 * 60_000L
const val HEARING_RESET_AFTER_SILENCE_MS = 30 * 60_000L

private const val MAX_TICK_GAP_MS = 10_000L

/**
 * Feeds one tick into the guard. Loud time only builds up while [playing] and [levelFraction] is
 * at or above [HEARING_LOUD_LEVEL]. After [HEARING_RESET_AFTER_SILENCE_MS] of quiet the loud time
 * starts again from zero. At [HEARING_WARN_AFTER_MS] the warning fires once and the loud time
 * resets; it can fire again an hour later.
 */
fun advanceHearingGuard(state: HearingGuardState, nowMs: Long, playing: Boolean, levelFraction: Float): HearingGuardState {
    val delta = if (state.lastTickAtMs == 0L) 0L else (nowMs - state.lastTickAtMs).coerceIn(0L, MAX_TICK_GAP_MS)
    val loud = playing && levelFraction >= HEARING_LOUD_LEVEL
    var loudMs = state.loudMs
    var quietSince = state.quietSinceMs
    var warnedAt = state.warnedAtMs
    var warnedNow = false
    if (loud) {
        quietSince = 0L
        loudMs += delta
    } else {
        if (quietSince == 0L) quietSince = nowMs
        if (nowMs - quietSince >= HEARING_RESET_AFTER_SILENCE_MS) loudMs = 0L
    }
    if (loudMs >= HEARING_WARN_AFTER_MS && (warnedAt == 0L || nowMs - warnedAt >= HEARING_WARN_AFTER_MS)) {
        warnedAt = nowMs
        loudMs = 0L
        warnedNow = true
    }
    return HearingGuardState(loudMs = loudMs, lastTickAtMs = nowMs, warnedAtMs = warnedAt, quietSinceMs = quietSince, warnedNow = warnedNow)
}
