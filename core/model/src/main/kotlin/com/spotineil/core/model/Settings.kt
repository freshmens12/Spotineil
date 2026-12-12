package com.spotineil.core.model

enum class ThemeMode { System, Light, Dark, Amoled, Glass, Midnight, Sepia }

/** Preset accent colors (ARGB). The first one is the default Spotineil green. */
enum class AccentColor(val argb: Long) {
    Rose(0xFFFF4D6D),
    Green(0xFF1ED760),
    Teal(0xFF2DD4BF),
    Blue(0xFF4F8CFF),
    Purple(0xFFA78BFA),
    Pink(0xFFF472B6),
    Orange(0xFFFB923C),
    Yellow(0xFFFACC15),
}

/** How one song hands over to the next. */
enum class TransitionMode { Off, Crossfade, AutoMix }

/** How the cover moves on the Now playing screen (Settings → Appearance → Cover style). */
enum class CoverStyle {
    /** A plain, still cover. */
    Still,

    /** Slowly zooms and drifts, pulses with the music and glows in its own colours. */
    Living,

    /** A spinning vinyl record with the cover as its label, and a tonearm that drops on play. */
    Vinyl,

    /** A spinning CD with the cover printed on it and a rainbow sheen. */
    Disc,

    /** Bounces on the beat. */
    Beat,

    /** Floats and tilts in 3D. */
    Tilt,

    /** Rings ripple out from the cover on the beat. */
    Ripples,

    /** A cassette tape with the cover as its label, its reels turning while the song plays. */
    Cassette,

    /** A neon light in the cover's colours runs around its edge and flares on the beat. */
    Neon,
}

/**
 * What the cover visualizer draws over the artwork on Now playing
 * (Settings → Appearance → Cover visualizer, or the cover style sheet).
 */
enum class VisualizerStyle {
    /** A row of loudness bars along the bottom. */
    Bars,

    /** Rolling bands of light that rise with the loudness. */
    Waves,

    /** A ring on every beat, and specks of light drifting up through the picture. */
    Lights,

    /** A row of dots along the bottom, bouncing with the music. */
    Dots,

    /** Bars, waves, lights and dots together. */
    All,
}

/**
 * Equalizer presets as gains in dB for 5 bands (60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz).
 * [Custom] uses the gains the person set.
 */
enum class EqPreset(val gains: List<Int>) {
    Flat(listOf(0, 0, 0, 0, 0)),
    BassBoost(listOf(6, 4, 0, 0, 0)),
    Vocal(listOf(-2, 0, 4, 3, 0)),
    Rock(listOf(4, 2, -1, 2, 4)),
    Pop(listOf(-1, 2, 4, 2, -1)),
    Treble(listOf(0, 0, 0, 3, 6)),
    Custom(listOf(0, 0, 0, 0, 0)),
}

/** Centre frequencies (Hz) of the 5 equalizer bands shown in Settings. */
val EQ_BANDS_HZ = listOf(60, 230, 910, 3_600, 14_000)

/** An equalizer curve the listener saved, or brought in from another phone. */
@kotlinx.serialization.Serializable
data class SavedEqPreset(val name: String, val gains: List<Int>)

/** Keeps only a usable curve: a name, and 5 bands within -10..10 dB. */
fun SavedEqPreset.sanitized(): SavedEqPreset? {
    val cleanName = name.trim().take(40)
    if (cleanName.isEmpty() || gains.size != EQ_BANDS_HZ.size) return null
    return SavedEqPreset(cleanName, gains.map { it.coerceIn(-10, 10) })
}

/**
 * The small JSON file behind "Export presets" and "Import presets": a list of saved curves, so
 * the file from one phone drops straight into another.
 */
object EqPresetFile {
    private val json = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val listSerializer =
        kotlinx.serialization.builtins.ListSerializer(SavedEqPreset.serializer())

    fun encode(presets: List<SavedEqPreset>): String =
        json.encodeToString(listSerializer, presets.mapNotNull { it.sanitized() })

    /** The curves in [text], or null when the file is not a presets file. */
    fun decode(text: String): List<SavedEqPreset>? = runCatching {
        json.decodeFromString(listSerializer, text.trim())
    }.getOrNull()?.mapNotNull { it.sanitized() }?.distinctBy { it.name.lowercase() }
}

/** Sound settings, applied by the player. */
data class AudioSettings(
    val eqEnabled: Boolean = false,
    val eqPreset: EqPreset = EqPreset.Flat,
    /** Gains (dB, -10..10) of the 5 bands for [EqPreset.Custom]. */
    val eqCustom: List<Int> = listOf(0, 0, 0, 0, 0),
    /** Evens out loud and quiet songs. */
    val volumeLeveling: Boolean = false,
    /** Skips silent parts (useful for podcasts). */
    val skipSilence: Boolean = false,
    /** Playback speed for podcast episodes (music always plays at 1x). */
    val podcastSpeed: Float = 1f,
) {
    /** The gains in use. */
    val gains: List<Int> get() = if (eqPreset == EqPreset.Custom) eqCustom else eqPreset.gains
}

/** How big the app's text is drawn (Settings → Appearance → Text size). */
enum class TextSize(val scale: Float) {
    Small(0.88f),
    Normal(1.0f),
    Large(1.12f),
    Larger(1.25f),
}

/** The typeface every screen uses (Settings → Appearance → Font). */
enum class AppFont {
    /** The bundled Manrope, the app's own font. */
    Manrope,

    /** The phone's plain sans-serif font (Roboto on most phones). */
    Sans,

    /** The phone's serif font. */
    Serif,

    /** Fixed-width letters, like a typewriter. */
    Monospace,

    /** The phone's handwriting-style font. */
    Cursive,
}

/** Colour every piece of text uses (Settings → Appearance → Text color). */
enum class TextColor(val argb: Long?) {
    /** Whatever the theme says: white on dark, near-black on light. */
    Default(null),
    White(0xFFFFFFFF),
    Cream(0xFFFFE9C7),
    Grey(0xFFC8C8C8),
    Black(0xFF101010),
    Mint(0xFFB8F5C8),
    Sky(0xFFB3D9FF),
    Lavender(0xFFD9C9FF),
    Gold(0xFFFFD166),
    Rose(0xFFFFB3C1),
}

enum class AppLanguage(val tag: String) {
    System(""),
    English("en"),
    Spanish("es"),
    Tagalog("fil"),
}

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.Dark,
    val accent: AccentColor = AccentColor.Green,
    /** How big the text is drawn. */
    val textSize: TextSize = TextSize.Normal,
    /** The typeface. */
    val font: AppFont = AppFont.Manrope,
    /** The colour of the text, or [TextColor.Default] for the theme's own. */
    val textColor: TextColor = TextColor.Default,
    val dataSaver: Boolean = false,
    val language: AppLanguage = AppLanguage.System,
    val librarySort: LibrarySort = LibrarySort.Recent,
    val libraryGrid: Boolean = false,
    val transition: TransitionMode = TransitionMode.Off,
    val audio: AudioSettings = AudioSettings(),
    val downloads: DownloadSettings = DownloadSettings(),
    /** How the cover moves on the Now playing screen. */
    val coverStyle: CoverStyle = CoverStyle.Living,
    /** Albums with motion artwork on Apple Music play it as the cover. */
    val animatedArtwork: Boolean = true,
    /** Use Android 12+ system accent colors (Material You). */
    val useSystemColors: Boolean = false,
    /** Audio-reactive visualizer over the cover art. */
    val visualizerEnabled: Boolean = false,
    /** What that visualizer shows. */
    val visualizerStyle: VisualizerStyle = VisualizerStyle.All,
    /** The line being sung shows in the media notification, on the lock screen and in pop-ups. */
    val lockScreenLyrics: Boolean = true,
    /**
     * Keep a crash report on the phone when the app stops, so it can be read and shared. Off by
     * default: nothing is saved, and nothing is ever sent by itself either way.
     */
    val crashLogsEnabled: Boolean = false,
    /**
     * The free, no-account app is in use. False only on the very first launch, when the Welcome
     * screen is shown; its "Get started" button turns this on.
     */
    val guestMode: Boolean = false,
)

/** The file type songs are saved as. */
@kotlinx.serialization.Serializable
enum class DownloadFormat {
    /** As YouTube sends it (.opus or .m4a): best quality, no conversion, fastest. */
    Automatic,
    /** MP3 (192 kbps): plays everywhere, including old players and cars. */
    Mp3,
    /** M4A (AAC, 256 kbps): plays everywhere, smaller than MP3 for the same quality. */
    M4a,
}

data class DownloadSettings(
    val format: DownloadFormat = DownloadFormat.Automatic,
    /** Ask for the file type with every download ([format] is what is picked to begin with). */
    val ask: Boolean = true,
    /** Songs downloaded at the same time (1..[MAX_PARALLEL]); the rest wait in line. */
    val maxParallel: Int = 3,
    /** A folder picked by the person (a storage-access tree link), or null for Music/Spotineil. */
    val folderUri: String? = null,
    /** That folder's name, to show in Settings. */
    val folderName: String? = null,
    /** Only download on Wi-Fi; paused on mobile data. */
    val wifiOnly: Boolean = false,
    /**
     * Keep downloaded songs (and podcast episodes) under this many GB; 0 = no limit. When the
     * limit is passed, the least recently played downloads are deleted first.
     */
    val storageCapGb: Int = 0,
    /** Save new episodes of followed podcasts by themselves (the Wi-Fi rule still applies). */
    val autoDownloadPodcasts: Boolean = false,
    val video: VideoDownloadSettings = VideoDownloadSettings(),
) {
    companion object {
        const val MAX_PARALLEL = 10
    }
}

/** What is already picked when a music video is downloaded, and where it goes. */
data class VideoDownloadSettings(
    /** 720, 1080, 1440 (2K) or 2160 (4K). A video without that size starts at its closest smaller one. */
    val quality: Int = 1080,
    val format: VideoFileFormat = VideoFileFormat.Mp4,
    /** Ask for the size and file type with every download, instead of using these right away. */
    val ask: Boolean = true,
    /** A folder picked by the person, or null for Movies/Spotineil. */
    val folderUri: String? = null,
    val folderName: String? = null,
) {
    companion object {
        val QUALITIES = listOf(720, 1080, 1440, 2160)
    }
}
