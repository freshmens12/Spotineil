package com.spotineil.core.data.innertube

import com.metrolist.innertubex.models.YouTubeLocale
import java.util.Locale

/**
 * The YouTube Music locale for this phone, reduced to values YouTube actually accepts.
 *
 * Android hands out tags YouTube Music has no interface for — `en-PH`, `en-CA`, `ar-SA`,
 * `ceb-PH` — and a country it refuses as `gl` (`CN`, `MO`, `IR`, and every country YouTube
 * Music does not serve). Sending one makes every search, chart, artist page and suggestion
 * fail with HTTP 400, which reached the screens as "Something went wrong.".
 *
 * The phone's language is reduced to its base tag ([YOUTUBE_LANGUAGES], with Chinese keeping
 * its script), and its country is used only when YouTube Music serves it ([YOUTUBE_REGIONS]).
 * Anything else falls back to English (US), which always works.
 */
internal fun youtubeLocale(locale: Locale): YouTubeLocale {
    val language = locale.language.lowercase(Locale.ROOT)
    val country = locale.country.uppercase(Locale.ROOT)
    val hl = when {
        language == "zh" -> when {
            locale.script == "Hant" || country == "TW" -> "zh-TW"
            country == "HK" || country == "MO" -> "zh-HK"
            else -> "zh"
        }
        language in LANGUAGE_ALIASES -> LANGUAGE_ALIASES.getValue(language)
        language in YOUTUBE_LANGUAGES -> language
        else -> "en"
    }
    val gl = country.takeIf { it in YOUTUBE_REGIONS } ?: "US"
    return YouTubeLocale(gl = gl, hl = hl)
}

/** English (US): a locale YouTube Music always answers, used when the phone's is refused. */
internal val YOUTUBE_FALLBACK_LOCALE = YouTubeLocale(gl = "US", hl = "en")

/** The base language tags YouTube Music has an interface for (checked 2026-12-14). */
private val YOUTUBE_LANGUAGES = setOf(
    "af", "am", "ar", "az", "be", "bg", "bn", "bs", "ca", "cs", "da", "de", "el", "en", "es",
    "et", "eu", "fa", "fi", "fil", "fr", "gl", "gu", "he", "hi", "hr", "hu", "hy", "id", "is",
    "it", "ja", "ka", "kk", "km", "kn", "ko", "ky", "lo", "lt", "lv", "mk", "ml", "mn", "mr",
    "ms", "my", "ne", "nl", "no", "pa", "pl", "pt", "ro", "ru", "si", "sk", "sl", "sq",
    "sr", "sv", "sw", "ta", "te", "th", "tr", "uk", "ur", "uz", "vi", "zh", "zu",
)

/** Older tags that mean the same language as one YouTube Music knows. */
private val LANGUAGE_ALIASES = mapOf(
    "in" to "id",
    "iw" to "he",
    "mo" to "ro",
    "nb" to "no",
    "nn" to "no",
    "sh" to "sr",
    "tl" to "fil",
)

/**
 * The countries YouTube Music serves as `gl` (checked against WEB_REMIX on 2026-12-14).
 * A country outside this list is refused with HTTP 400 for every request, so those phones
 * send US instead.
 */
private val YOUTUBE_REGIONS = setOf(
    "AE", "AR", "AM", "AT", "AU", "AZ", "BA", "BD", "BE", "BG", "BH", "BO", "BR", "BY", "CA",
    "CH", "CL", "CO", "CR", "CY", "CZ", "DE", "DK", "DO", "DZ", "EC", "EE", "EG", "ES", "FI",
    "FR", "GB", "GE", "GH", "GR", "GT", "HK", "HN", "HR", "HU", "ID", "IE", "IL", "IN", "IQ",
    "IS", "IT", "JM", "JO", "JP", "KE", "KH", "KR", "KW", "KZ", "LA", "LB", "LI", "LK", "LT",
    "LU", "LV", "LY", "MA", "MD", "ME", "MK", "MT", "MX", "MY", "NG", "NI", "NL", "NO", "NP",
    "NZ", "OM", "PA", "PE", "PG", "PH", "PK", "PL", "PR", "PT", "PY", "QA", "RO", "RS", "RU",
    "SA", "SE", "SG", "SI", "SK", "SN", "SV", "TH", "TN", "TR", "TW", "TZ", "UA", "UG", "US",
    "UY", "VE", "VN", "YE", "ZA", "ZW",
)
