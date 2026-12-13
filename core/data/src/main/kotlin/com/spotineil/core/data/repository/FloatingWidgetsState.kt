package com.spotineil.core.data.repository

import com.spotineil.core.model.FloatRect
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Where the floating widgets are right now, in pixels on the full screen: the Home
 * microphone button and the floating mini player. Each reports its own rect when it is
 * dropped (and when it first appears), so the other can move aside instead of resting on
 * top of it. Memory-only by design: a cold start forgets both, exactly like party
 * membership does.
 */
@Singleton
class FloatingWidgetsState @Inject constructor() {

    private val _micRect = MutableStateFlow<FloatRect?>(null)
    val micRect: StateFlow<FloatRect?> = _micRect.asStateFlow()

    private val _playerRect = MutableStateFlow<FloatRect?>(null)
    val playerRect: StateFlow<FloatRect?> = _playerRect.asStateFlow()

    fun reportMic(rect: FloatRect) {
        _micRect.value = rect
    }

    fun reportPlayer(rect: FloatRect) {
        _playerRect.value = rect
    }

    /** The floating player is not on screen (bottom mode, or nothing loaded): forget its rect. */
    fun clearPlayer() {
        _playerRect.value = null
    }
}
