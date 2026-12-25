package com.spotineil.core.player.local

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The party-mode lock, outside the player UI. The passcode screen itself lives in the player
 * screen (`PlayerHost` in feature:player) and mirrors its locked state here, so the controls
 * that live outside that screen — the media notification, the lock screen, Bluetooth and
 * Android Auto transport buttons (all of which arrive through the session player), and the
 * home-screen widget buttons — can all honour the same lock instead of only the big buttons.
 *
 * While [locked] is true the session player refuses pause/play/seek/skip commands. Unlocking
 * happens in the app (the lock button there); nothing outside can clear it.
 */
object PartyGate {

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    fun setLocked(value: Boolean) {
        _locked.value = value
    }

    /** True when a Quick Settings tile asked the player to start party mode (one-shot). */
    private val _startRequested = MutableStateFlow(false)
    val startRequested: StateFlow<Boolean> = _startRequested.asStateFlow()

    fun requestStart() {
        _startRequested.value = true
    }

    fun consumeStartRequest() {
        _startRequested.value = false
    }
}
