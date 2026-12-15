package com.spotineil.core.data.repository

import androidx.datastore.preferences.core.mutablePreferencesOf
import com.spotineil.core.model.CoverStyle
import com.spotineil.core.model.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Immersive cover switch and the cover-style sheet share one stored choice: turning Immersive
 * on remembers the style it replaced, turning it off brings that style back (Still when there was
 * none), and picking a style in the sheet records it the same way.
 */
class ImmersiveCoverSettingsTest {

    private fun styleOf(prefs: androidx.datastore.preferences.core.MutablePreferences) =
        prefs.storedCoverStyle()

    private fun previousOf(prefs: androidx.datastore.preferences.core.MutablePreferences) =
        prefs[PREVIOUS_COVER_STYLE_KEY]?.let { name -> CoverStyle.entries.firstOrNull { it.name == name } }

    @Test
    fun `turning immersive on remembers the style it replaces`() {
        val prefs = mutablePreferencesOf(COVER_STYLE_KEY to "Vinyl")
        prefs.applyImmersiveCover(true)
        assertEquals(CoverStyle.Immersive, styleOf(prefs))
        assertEquals(CoverStyle.Vinyl, previousOf(prefs))
    }

    @Test
    fun `turning immersive off restores the previous style`() {
        val prefs = mutablePreferencesOf(COVER_STYLE_KEY to "Immersive", PREVIOUS_COVER_STYLE_KEY to "Beat")
        prefs.applyImmersiveCover(false)
        assertEquals(CoverStyle.Beat, styleOf(prefs))
    }

    @Test
    fun `turning immersive off with no previous style gives still`() {
        val prefs = mutablePreferencesOf(COVER_STYLE_KEY to "Immersive")
        prefs.applyImmersiveCover(false)
        assertEquals(CoverStyle.Still, styleOf(prefs))
    }

    @Test
    fun `turning immersive off when it is already off changes nothing`() {
        val prefs = mutablePreferencesOf(COVER_STYLE_KEY to "Tilt")
        prefs.applyImmersiveCover(false)
        assertEquals(CoverStyle.Tilt, styleOf(prefs))
        assertNull(previousOf(prefs))
    }

    @Test
    fun `picking immersive in the sheet is the same stored choice`() {
        val prefs = mutablePreferencesOf(COVER_STYLE_KEY to "Cassette")
        prefs.applyCoverStyleChoice(CoverStyle.Immersive)
        assertEquals(CoverStyle.Immersive, styleOf(prefs))
        assertEquals(CoverStyle.Cassette, previousOf(prefs))
        // And the switch turns it back off to that style.
        prefs.applyImmersiveCover(false)
        assertEquals(CoverStyle.Cassette, styleOf(prefs))
    }

    @Test
    fun `picking immersive twice keeps the first previous style`() {
        val prefs = mutablePreferencesOf(COVER_STYLE_KEY to "Disc")
        prefs.applyCoverStyleChoice(CoverStyle.Immersive)
        prefs.applyImmersiveCover(true)
        assertEquals(CoverStyle.Disc, previousOf(prefs))
    }

    @Test
    fun `picking another style while immersive is on stores that style`() {
        val prefs = mutablePreferencesOf(COVER_STYLE_KEY to "Living", PREVIOUS_COVER_STYLE_KEY to "Living")
        prefs.applyCoverStyleChoice(CoverStyle.Immersive)
        prefs.applyCoverStyleChoice(CoverStyle.Ripples)
        assertEquals(CoverStyle.Ripples, styleOf(prefs))
    }

    @Test
    fun `the top cover shows by default`() {
        assertTrue(UserSettings().showCoverAtTopOnScroll)
    }
}
