package com.spotineil.core.player

/** A–B repeat points of the current song (not saved; cleared when the song changes). */
data class AbRepeatState(val aMs: Long? = null, val bMs: Long? = null) {
    val isLooping: Boolean get() = aMs != null && bMs != null && bMs!! > aMs!!
}

/** What the next tap on the A–B button does. */
enum class AbStep { SetA, SetB, On }

const val AB_REPEAT_MIN_MS = 1_000L

/** Off → A → B (looping) → Off. A B point too close to A moves A instead. */
fun nextAbRepeatOnTap(state: AbRepeatState, positionMs: Long): AbRepeatState {
    val pos = positionMs.coerceAtLeast(0L)
    val a = state.aMs
    val b = state.bMs
    return when {
        a == null -> AbRepeatState(aMs = pos)
        b == null -> if (pos >= a + AB_REPEAT_MIN_MS) AbRepeatState(aMs = a, bMs = pos) else AbRepeatState(aMs = pos)
        state.isLooping -> AbRepeatState()
        else -> AbRepeatState(aMs = pos)
    }
}

fun shouldLoopBack(state: AbRepeatState, positionMs: Long): Boolean =
    state.isLooping && positionMs >= state.bMs!!

fun AbRepeatState.step(): AbStep = when {
    aMs == null -> AbStep.SetA
    !isLooping -> AbStep.SetB
    else -> AbStep.On
}
