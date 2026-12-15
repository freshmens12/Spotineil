package com.spotineil.core.data.innertube

import com.metrolist.innertubex.models.YouTubeLocale
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The exact tags that used to break search (YouTube Music answers "en-PH", "ar-SA" and a
 * country it does not serve with HTTP 400) and the ones that must stay as they are.
 */
class YouTubeLocaleSupportTest {

    private fun locale(tag: String): Locale = Locale.forLanguageTag(tag)

    @Test
    fun `drops a region from the language but keeps a served country`() {
        assertEquals(YouTubeLocale("PH", "en"), youtubeLocale(locale("en-PH")))
        assertEquals(YouTubeLocale("CA", "en"), youtubeLocale(locale("en-CA")))
        assertEquals(YouTubeLocale("SA", "ar"), youtubeLocale(locale("ar-SA")))
        assertEquals(YouTubeLocale("AT", "de"), youtubeLocale(locale("de-AT")))
        assertEquals(YouTubeLocale("PH", "en"), youtubeLocale(locale("ceb-PH")))
    }

    @Test
    fun `keeps locales YouTube Music already accepts`() {
        assertEquals(YouTubeLocale("PH", "fil"), youtubeLocale(locale("fil-PH")))
        assertEquals(YouTubeLocale("US", "en"), youtubeLocale(locale("en-US")))
        assertEquals(YouTubeLocale("ES", "es"), youtubeLocale(locale("es-ES")))
        assertEquals(YouTubeLocale("JP", "ja"), youtubeLocale(locale("ja-JP")))
    }

    @Test
    fun `keeps the Chinese script`() {
        assertEquals(YouTubeLocale("TW", "zh-TW"), youtubeLocale(locale("zh-Hant-TW")))
        assertEquals(YouTubeLocale("TW", "zh-TW"), youtubeLocale(locale("zh-TW")))
        assertEquals(YouTubeLocale("HK", "zh-HK"), youtubeLocale(locale("zh-HK")))
        assertEquals(YouTubeLocale("US", "zh-HK"), youtubeLocale(locale("zh-MO")))
        assertEquals(YouTubeLocale("US", "zh"), youtubeLocale(locale("zh-Hans-CN")))
    }

    @Test
    fun `falls back to US for countries YouTube Music does not serve`() {
        assertEquals(YouTubeLocale("US", "en"), youtubeLocale(locale("en-CN")))
        assertEquals(YouTubeLocale("US", "ar"), youtubeLocale(locale("ar-IR")))
        assertEquals(YouTubeLocale("US", "en"), youtubeLocale(locale("en-MO")))
        assertEquals(YouTubeLocale("US", "en"), youtubeLocale(locale("en-001")))
        assertEquals(YouTubeLocale("US", "en"), youtubeLocale(Locale.ROOT))
    }

    @Test
    fun `maps older and unknown language tags`() {
        assertEquals("fil", youtubeLocale(locale("tl-PH")).hl)
        assertEquals("id", youtubeLocale(locale("in-ID")).hl)
        assertEquals("he", youtubeLocale(locale("iw-IL")).hl)
        assertEquals("no", youtubeLocale(locale("nb-NO")).hl)
        assertEquals("sr", youtubeLocale(locale("sh-RS")).hl)
        assertEquals("en", youtubeLocale(locale("ha-NG")).hl)
        assertEquals("en", youtubeLocale(locale("jw-ID")).hl)
    }
}
