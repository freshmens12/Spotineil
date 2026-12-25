package com.spotineil.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.spotineil.core.model.AccentColor
import org.junit.Assert.assertTrue
import org.junit.Test

/** Contrast targets for the High contrast theme, for every accent colour. */
class HighContrastThemeTest {

    private fun accentScheme(accent: AccentColor): ColorScheme = highContrastScheme(Color(accent.argb))

    @Test
    fun `contrast ratio matches the WCAG reference values`() {
        assertEquals(21f, contrastRatio(Color.White, Color.Black), 0.01f)
        assertEquals(1f, contrastRatio(Color.Black, Color.Black), 0.01f)
        // #767676 on white is the well-known 4.54:1 boundary.
        assertEquals(4.54f, contrastRatio(Color(0xFF767676), Color.White), 0.02f)
    }

    @Test
    fun `main text on background and surface is at least 7 to 1`() {
        for (accent in AccentColor.entries) {
            val s = accentScheme(accent)
            val onBg = contrastRatio(s.onBackground, s.background)
            val onSurface = contrastRatio(s.onSurface, s.surface)
            assertTrue("$accent onBackground $onBg", onBg >= 7f)
            assertTrue("$accent onSurface $onSurface", onSurface >= 7f)
            assertTrue("$accent background is pure black", s.background == Color.Black)
            assertTrue("$accent surface is pure black", s.surface == Color.Black)
        }
    }

    @Test
    fun `secondary text on surface is at least 4_5 to 1`() {
        for (accent in AccentColor.entries) {
            val s = accentScheme(accent)
            val ratio = contrastRatio(s.onSurfaceVariant, s.surface)
            assertTrue("$accent onSurfaceVariant $ratio", ratio >= 4.5f)
        }
    }

    @Test
    fun `accent and its button text pass contrast for every accent`() {
        for (accent in AccentColor.entries) {
            val s = accentScheme(accent)
            val primaryOnBlack = contrastRatio(s.primary, Color.Black)
            val onPrimary = contrastRatio(s.onPrimary, s.primary)
            assertTrue("$accent primary on black $primaryOnBlack", primaryOnBlack >= 7f)
            assertTrue("$accent onPrimary $onPrimary", onPrimary >= 4.5f)
        }
    }

    @Test
    fun `borders and errors stay visible on black`() {
        for (accent in AccentColor.entries) {
            val s = accentScheme(accent)
            assertTrue(contrastRatio(s.outline, s.background) >= 7f)
            assertTrue(contrastRatio(s.outlineVariant, s.background) >= 4.5f)
            assertTrue(contrastRatio(s.error, s.background) >= 4.5f)
            assertTrue(contrastRatio(s.onError, s.error) >= 4.5f)
        }
    }

    private fun assertEquals(expected: Float, actual: Float, delta: Float) {
        assertTrue("expected $expected ± $delta, was $actual", kotlin.math.abs(expected - actual) <= delta)
    }
}
