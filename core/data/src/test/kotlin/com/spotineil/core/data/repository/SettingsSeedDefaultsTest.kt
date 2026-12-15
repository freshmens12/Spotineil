package com.spotineil.core.data.repository

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.spotineil.core.model.AppLanguage
import com.spotineil.core.model.ThemeMode
import com.spotineil.core.model.UserSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one-time default a new install gets: English. It must never overwrite a language the person
 * chose, or one the account backup brought back to this phone.
 */
class SettingsSeedDefaultsTest {

    private val languageKey = stringPreferencesKey("language")
    private val themeKey = stringPreferencesKey("theme_mode")

    private fun language(prefs: Preferences) = prefs[languageKey]
    private fun theme(prefs: Preferences) = prefs[themeKey]

    @Test
    fun `a phone with no language stored is seeded`() {
        val prefs = mutablePreferencesOf()
        assertTrue(prefs.setLanguageIfUnset(AppLanguage.English))
        assertEquals("English", language(prefs))
    }

    @Test
    fun `a picked language is kept`() {
        val prefs = mutablePreferencesOf(languageKey to "Spanish")
        assertFalse(prefs.setLanguageIfUnset(AppLanguage.English))
        assertEquals("Spanish", language(prefs))
    }

    @Test
    fun `a restored Automatic is kept`() {
        val prefs = mutablePreferencesOf(languageKey to "System")
        assertFalse(prefs.setLanguageIfUnset(AppLanguage.English))
        assertEquals("System", language(prefs))
    }

    @Test
    fun `the language seed leaves the theme as it is`() {
        val prefs = mutablePreferencesOf(themeKey to "Light")
        assertTrue(prefs.setLanguageIfUnset(AppLanguage.English))
        assertEquals("Light", theme(prefs))
        assertEquals("English", language(prefs))
    }

    @Test
    fun `the default theme is dark again`() {
        assertEquals(ThemeMode.Dark, UserSettings().themeMode)
    }

    @Test
    fun `a new phone has no background of its own`() {
        assertNull(UserSettings().backgroundUri)
        assertFalse(UserSettings().backgroundIsVideo)
    }
}
