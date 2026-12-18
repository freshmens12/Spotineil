package com.spotineil.core.model

/**
 * The Support the Developer popup's saved state. Listening time is accumulated in milliseconds
 * across sessions; [lastPromptAtMs] is the total listening time when the popup was last shown,
 * so it waits for another [COOLDOWN_MS] of listening before it can appear again.
 */
data class SupportPromptState(
    val totalListeningMs: Long = 0L,
    val lastPromptAtMs: Long = 0L,
    val dismissed: Boolean = false,
    val supportOpened: Boolean = false,
) {
    /** True when the popup may be shown now (the screen decides whether it is a good moment). */
    fun isEligible(
        thresholdMs: Long = THRESHOLD_MS,
        cooldownMs: Long = COOLDOWN_MS,
    ): Boolean = !supportOpened &&
        totalListeningMs >= thresholdMs &&
        totalListeningMs - lastPromptAtMs >= cooldownMs

    companion object {
        /** 100 minutes of actual music playback. */
        const val THRESHOLD_MS = 100L * 60_000L

        /** Another 100 minutes before asking again after "Maybe Later" or a close. */
        const val COOLDOWN_MS = THRESHOLD_MS
    }
}
