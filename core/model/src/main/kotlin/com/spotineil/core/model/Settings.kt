package com.spotineil.core.model

enum class ThemeMode {
    System,
    Light,
    Dark,
    Amoled,
    /** Frosted panels over a deep navy gradient backdrop. */
    Glass,
    /** Panels you can see straight through, over a picture, a video or the theme's own colour. */
    SoftGlass,
    Midnight,
    Sepia,
    /** Flat pure black with pure white text, a lightened accent and bright borders. */
    HighContrast,
}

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

/** Stream quality asked from YouTube Music for on-device streaming (Settings → Playback → Audio quality). */
enum class AudioStreamQuality { Low, Normal, High }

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

    /**
     * The artwork fills the whole top of Now playing, edge to edge, with the title, lyric line,
     * buttons and seek bar over it. Its full-screen view turns the phone sideways for the lyrics.
     */
    Immersive,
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
    /** Custom fades (Settings → Playback → Playback Fade). All off by default: normal playback. */
    val fadeInEnabled: Boolean = false,
    val fadeOutEnabled: Boolean = false,
    /** How long a fade-in or fade-out lasts, in seconds (1..10). */
    val fadeInSeconds: Int = 3,
    val fadeOutSeconds: Int = 3,
    /** Also fade in when paused music resumes (not only when a song starts). */
    val fadeOnResume: Boolean = false,
    /** Fade out and back in around next/previous skips. */
    val fadeOnSkip: Boolean = false,
    /** Plays left and right channels together, so both are heard in one earphone. */
    val monoAudio: Boolean = false,
    /** Stream quality for on-device streaming (default High). */
    val streamQuality: AudioStreamQuality = AudioStreamQuality.High,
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
    XLarge(1.4f),
    Huge(1.6f),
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
    Portuguese("pt"),
}

/**
 * Where the mini player lives while a song is loaded. [Bottom] is the docked bar above the
 * navigation (the default); the floating modes replace it with a draggable widget.
 */
enum class MiniPlayerDisplay {
    /** The mini player docked above the bottom navigation, as always. */
    Bottom,

    /** A small floating music button; tapping it expands to the floating mini-player bar. */
    FloatingIcon,

    /** The whole mini-player bar floats and can be dragged anywhere. */
    FloatingBar,
}

/** One customizable player gesture (Settings → Playback → Player Gestures). */
enum class GestureSlot {
    DoubleTapArtwork,
    DoubleTapRight,
    SwipeUp,
    SwipeDown,
    LongPressArtwork,
}

/** What a [GestureSlot] does when it is performed on the full player. */
enum class GestureAction {
    None,
    Like,
    OpenLyrics,
    Minimize,
    Forward10,
    Back10,
    Next,
    Previous,
    TogglePlayPause,
    CoverSheet,
    Visualizer,
}

/** The chosen [GestureAction] per [GestureSlot]; defaults match the long-standing behaviour. */
data class GestureConfig(
    val doubleTapArtwork: GestureAction = GestureAction.Like,
    val doubleTapRight: GestureAction = GestureAction.Forward10,
    val swipeUp: GestureAction = GestureAction.OpenLyrics,
    val swipeDown: GestureAction = GestureAction.Minimize,
    val longPressArtwork: GestureAction = GestureAction.CoverSheet,
) {
    fun actionFor(slot: GestureSlot): GestureAction = when (slot) {
        GestureSlot.DoubleTapArtwork -> doubleTapArtwork
        GestureSlot.DoubleTapRight -> doubleTapRight
        GestureSlot.SwipeUp -> swipeUp
        GestureSlot.SwipeDown -> swipeDown
        GestureSlot.LongPressArtwork -> longPressArtwork
    }

    fun with(slot: GestureSlot, action: GestureAction): GestureConfig = when (slot) {
        GestureSlot.DoubleTapArtwork -> copy(doubleTapArtwork = action)
        GestureSlot.DoubleTapRight -> copy(doubleTapRight = action)
        GestureSlot.SwipeUp -> copy(swipeUp = action)
        GestureSlot.SwipeDown -> copy(swipeDown = action)
        GestureSlot.LongPressArtwork -> copy(longPressArtwork = action)
    }
}

/** An optional full-player button that Settings → Playback → Player Buttons can hide or move. */
enum class PlayerButtonKey {
    Shuffle, Repeat, Like, Download, SleepTimer, CarMode, PartyMode,
    Devices, Lyrics, AddToPlaylist, Queue,
}

/** Ready-made button arrangements; [Custom] means the listener changed things by hand. */
enum class PlayerButtonPreset { Minimal, Standard, Advanced, Custom }

/**
 * Which optional player buttons show, and the order of the bottom action row. Previous,
 * Play/Pause and Next are never customizable — they always stay.
 */
data class PlayerButtonLayout(
    val preset: PlayerButtonPreset = PlayerButtonPreset.Standard,
    val hidden: Set<PlayerButtonKey> = emptySet(),
    val bottomRowOrder: List<PlayerButtonKey> = DEFAULT_BOTTOM_ROW_ORDER,
) {
    companion object {
        val DEFAULT_BOTTOM_ROW_ORDER: List<PlayerButtonKey> = listOf(
            PlayerButtonKey.Devices,
            PlayerButtonKey.Lyrics,
            PlayerButtonKey.AddToPlaylist,
            PlayerButtonKey.Queue,
        )

        /** The layout a preset starts from (Custom keeps the current one). */
        fun forPreset(preset: PlayerButtonPreset, current: PlayerButtonLayout): PlayerButtonLayout = when (preset) {
            PlayerButtonPreset.Minimal -> PlayerButtonLayout(
                preset = PlayerButtonPreset.Minimal,
                hidden = setOf(
                    PlayerButtonKey.Shuffle,
                    PlayerButtonKey.Repeat,
                    PlayerButtonKey.Devices,
                    PlayerButtonKey.AddToPlaylist,
                    PlayerButtonKey.CarMode,
                    PlayerButtonKey.PartyMode,
                ),
                bottomRowOrder = DEFAULT_BOTTOM_ROW_ORDER,
            )
            PlayerButtonPreset.Standard -> PlayerButtonLayout(preset = PlayerButtonPreset.Standard)
            PlayerButtonPreset.Advanced -> PlayerButtonLayout(
                preset = PlayerButtonPreset.Advanced,
                bottomRowOrder = listOf(
                    PlayerButtonKey.Queue,
                    PlayerButtonKey.Lyrics,
                    PlayerButtonKey.AddToPlaylist,
                    PlayerButtonKey.Devices,
                ),
            )
            PlayerButtonPreset.Custom -> current.copy(preset = PlayerButtonPreset.Custom)
        }
    }
}

/** How often playlists get a cleanup suggestion badge (never means only on demand). */
enum class CleanupReminderFrequency { Never, Weekly, Monthly }

/** Automatic Playlist Cleanup switches (Settings → Library). Nothing deletes without approval. */
data class PlaylistCleanupSettings(
    val enabled: Boolean = true,
    val checkDuplicates: Boolean = true,
    val checkUnavailable: Boolean = true,
    val checkInactive: Boolean = true,
    val reminderFrequency: CleanupReminderFrequency = CleanupReminderFrequency.Weekly,
    /** Remove exact duplicates found by a scan without asking first. Off by default. */
    val autoApplyDuplicates: Boolean = false,
)

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.Dark,
    val accent: AccentColor = AccentColor.Green,
    /**
     * The picture or video the person picked as the background behind every screen
     * (Settings → Appearance). Null means the theme's own background.
     */
    val backgroundUri: String? = null,
    /** True when [backgroundUri] is a video that loops while the app is open. */
    val backgroundIsVideo: Boolean = false,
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
    /** Where the mini player is shown (see [MiniPlayerDisplay]). */
    val miniPlayerDisplay: MiniPlayerDisplay = MiniPlayerDisplay.Bottom,
    /**
     * Where the floating mini player was left, as fractions (0..1) of how far it can move
     * inside its container. Null until it is first dragged; the default spot is used then.
     */
    val floatingPlayerX: Float? = null,
    val floatingPlayerY: Float? = null,
    /** What the customizable player gestures do (see [GestureConfig]). */
    val gestures: GestureConfig = GestureConfig(),
    /**
     * On Now playing, a small player shows at the top once the cover has scrolled away
     * (Settings → Playback). On by default.
     */
    val showCoverAtTopOnScroll: Boolean = true,
    /** Intro/outro skipping (Settings → Playback). Off by default; see [SkipSegment]. */
    val skipIntroEnabled: Boolean = false,
    val skipOutroEnabled: Boolean = false,
    /** Default intro skipped on songs without their own setting, in seconds (0 = none). */
    val defaultIntroSeconds: Int = 0,
    /** Default outro skipped at the end of songs without their own setting, in seconds from the end. */
    val defaultOutroSeconds: Int = 0,
    /** Listening goals (Settings → Listening). Off by default; counted from the play log. */
    val goalsEnabled: Boolean = false,
    val dailyGoalMinutes: Int = 60,
    val weeklyGoalMinutes: Int = 300,
    /** Optional daily reminder at [goalReminderHour]:[goalReminderMinute] (24h clock values). */
    val goalRemindersEnabled: Boolean = false,
    val goalReminderHour: Int = 20,
    val goalReminderMinute: Int = 0,
    /**
     * Streaks/counts only look at listening from this moment (epoch ms; 0 = everything).
     * "Reset goal statistics" in Settings moves it to now.
     */
    val goalsBaselineEpochMs: Long = 0,
    /** The lyrics panel's look (see [LyricsAppearance]). */
    val lyricsAppearance: LyricsAppearance = LyricsAppearance(),
    /** Which optional player buttons show, and their order (see [PlayerButtonLayout]). */
    val playerButtons: PlayerButtonLayout = PlayerButtonLayout(),
    /** Playlist cleanup switches (see [PlaylistCleanupSettings]). */
    val playlistCleanup: PlaylistCleanupSettings = PlaylistCleanupSettings(),
    /** When a playlist cleanup scan last ran (epoch ms, 0 = never), for the reminder badge. */
    val cleanupLastScanAt: Long = 0,
    /** Stops decorative movement (covers, skeletons, background video and the like). */
    val reduceMotion: Boolean = false,
    /** Maximum playback volume in percent (50..100, 100 = off). Settings → Playback → Volume cap. */
    val hearingCapPercent: Int = 100,
    /** Shows a reminder after an hour of loud listening. */
    val hearingWarningEnabled: Boolean = true,
    /** Automatic backup to a local file the person picked (Settings → Data). Phone-only setting. */
    val autoBackupEnabled: Boolean = false,
    /** SAF document URI of the automatic backup file; null until chosen. */
    val autoBackupUri: String? = null,
    /** Days between automatic backups: 1, 7 or 30. */
    val autoBackupIntervalDays: Int = 7,
    /** When the last automatic (or "Back up now") backup succeeded, epoch ms; 0 = never. */
    val autoBackupLastAt: Long = 0L,
)

/**
 * One song's intro/outro skip setting, kept by stable id (its uri) in the skip-segments store.
 * [introMs] is how much of the start to jump over; [outroStartMs] is the timestamp (from the
 * song's start) at which playback moves on to the next song. Title/artist are only for the
 * "manage saved" list in Settings.
 */
/** How the sung line is picked out in the lyrics panel. */
enum class LyricsHighlight { Solid, Gradient, Underline, Glow, WordReveal }

/** How a line arrives when it becomes the sung one. */
enum class LyricsAnimation { Fade, SlideUp, Scale, WordReveal, None }

/** What sits behind the lyrics. Default keeps the player's artwork backdrop. */
enum class LyricsBackground { Default, Solid, Dark, Gradient, Accent }

/**
 * The dark shade behind the words on the sideways (landscape) Immersive full-screen lyrics.
 * None leaves the music video or artwork completely clear; the other steps darken it a little more.
 */
enum class LyricsShade(val alpha: Float) { None(0f), Light(0.25f), Medium(0.45f), Dark(0.65f), Solid(0.85f) }

/** How many lines the panel shows, and how big. */
enum class LyricsLayout { Full, Focused, CurrentOnly, Centered, Karaoke }

/** Font weight for lyrics; Follow keeps the panel's own weights. */
enum class LyricsWeight { Follow, Normal, Bold, ExtraBold }

/**
 * The lyrics panel's look (Settings → Appearance → Lyrics appearance). Defaults reproduce the
 * long-standing panel exactly: app font, solid highlight, fade, backdrop, full list.
 */
data class LyricsAppearance(
    val highlight: LyricsHighlight = LyricsHighlight.Solid,
    val animation: LyricsAnimation = LyricsAnimation.Fade,
    val background: LyricsBackground = LyricsBackground.Default,
    /** The shade behind the landscape Immersive full-screen lyrics; off keeps the video clear. */
    val shade: LyricsShade = LyricsShade.None,
    val layout: LyricsLayout = LyricsLayout.Full,
    /** Null follows the app's chosen font. */
    val font: AppFont? = null,
    /** Multiplies the panel's font sizes (0.8–1.6). */
    val fontScale: Float = 1f,
    val weight: LyricsWeight = LyricsWeight.Follow,
    val activeColor: TextColor = TextColor.Default,
    val inactiveColor: TextColor = TextColor.Default,
)

@kotlinx.serialization.Serializable
data class SkipSegment(
    val introMs: Long = 0,
    val outroStartMs: Long = 0,
    val title: String = "",
    val artist: String = "",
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
