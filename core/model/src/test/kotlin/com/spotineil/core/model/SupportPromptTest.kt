package com.spotineil.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportPromptTest {

    @Test
    fun `not eligible before 100 minutes`() {
        assertFalse(SupportPromptState(totalListeningMs = 99L * 60_000L).isEligible())
    }

    @Test
    fun `eligible at 100 minutes`() {
        assertTrue(SupportPromptState(totalListeningMs = 100L * 60_000L).isEligible())
    }

    @Test
    fun `dismissal waits for another 100 minutes`() {
        val dismissed = SupportPromptState(
            totalListeningMs = 100L * 60_000L,
            lastPromptAtMs = 100L * 60_000L,
            dismissed = true,
        )
        assertFalse(dismissed.isEligible())
        assertFalse(dismissed.copy(totalListeningMs = 199L * 60_000L).isEligible())
        assertTrue(dismissed.copy(totalListeningMs = 200L * 60_000L).isEligible())
    }

    @Test
    fun `opening support stops future prompts`() {
        assertFalse(
            SupportPromptState(
                totalListeningMs = 500L * 60_000L,
                supportOpened = true,
            ).isEligible(),
        )
    }
}
