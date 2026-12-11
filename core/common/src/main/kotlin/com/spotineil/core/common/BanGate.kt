package com.spotineil.core.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The server-driven ban lock, shared by every module that can reach the network or the player.
 * `PanelRepository` (core:data) is the only writer, mirroring the last panel answer here (and
 * persisting it); playback (core:player's session player), downloads and widget actions read
 * it. It lives in core:common because both of those layers sit above/below core:data.
 */
object BanGate {

    private val _banned = MutableStateFlow(false)
    val banned: StateFlow<Boolean> = _banned.asStateFlow()

    fun setBanned(value: Boolean) {
        _banned.value = value
    }
}
