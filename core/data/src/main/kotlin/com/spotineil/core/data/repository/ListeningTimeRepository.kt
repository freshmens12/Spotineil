package com.spotineil.core.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.spotineil.core.model.SupportPromptState
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Counts actual music playback time across sessions and remembers the Support the Developer
 * popup's state. Stored on the phone only in its own SharedPreferences file; no database change.
 */
@Singleton
class ListeningTimeRepository @Inject constructor(@ApplicationContext context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("listening_support", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        SupportPromptState(
            totalListeningMs = prefs.getLong(KEY_TOTAL, 0L),
            lastPromptAtMs = prefs.getLong(KEY_LAST_PROMPT, 0L),
            dismissed = prefs.getBoolean(KEY_DISMISSED, false),
            supportOpened = prefs.getBoolean(KEY_SUPPORT_OPENED, false),
        ),
    )
    val state: StateFlow<SupportPromptState> = _state.asStateFlow()

    /** Adds actual playback time. Called by the playback tracker only while music is playing. */
    @Synchronized
    fun addListeningMs(deltaMs: Long) {
        if (deltaMs <= 0L) return
        val current = _state.value
        val updated = current.copy(totalListeningMs = current.totalListeningMs + deltaMs)
        _state.value = updated
        prefs.edit().putLong(KEY_TOTAL, updated.totalListeningMs).apply()
    }

    /** The popup is now visible: remember it so it cannot show twice for the same threshold. */
    @Synchronized
    fun markPromptShown() {
        val current = _state.value
        val updated = current.copy(lastPromptAtMs = current.totalListeningMs)
        _state.value = updated
        prefs.edit().putLong(KEY_LAST_PROMPT, updated.lastPromptAtMs).apply()
    }

    /** "Maybe Later" or the close button: save the dismissal and start the cooldown. */
    @Synchronized
    fun dismissPrompt() {
        val current = _state.value
        val updated = current.copy(
            dismissed = true,
            lastPromptAtMs = maxOf(current.lastPromptAtMs, current.totalListeningMs),
        )
        _state.value = updated
        prefs.edit()
            .putBoolean(KEY_DISMISSED, true)
            .putLong(KEY_LAST_PROMPT, updated.lastPromptAtMs)
            .apply()
    }

    /** The Support the Developer button was used: do not ask again. */
    @Synchronized
    fun markSupportOpened() {
        val current = _state.value
        val updated = current.copy(
            supportOpened = true,
            lastPromptAtMs = maxOf(current.lastPromptAtMs, current.totalListeningMs),
        )
        _state.value = updated
        prefs.edit()
            .putBoolean(KEY_SUPPORT_OPENED, true)
            .putLong(KEY_LAST_PROMPT, updated.lastPromptAtMs)
            .apply()
    }

    private companion object {
        const val KEY_TOTAL = "total_listening_ms"
        const val KEY_LAST_PROMPT = "last_prompt_at_ms"
        const val KEY_DISMISSED = "dismissed"
        const val KEY_SUPPORT_OPENED = "support_opened"
    }
}
