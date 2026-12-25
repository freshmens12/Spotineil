package com.spotineil.core.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spotineil.core.model.AccentColor
import com.spotineil.core.model.AppFont
import com.spotineil.core.model.AppLanguage
import com.spotineil.core.model.AudioStreamQuality
import com.spotineil.core.model.CoverStyle
import com.spotineil.core.model.EqPresetFile
import com.spotineil.core.model.SavedEqPreset
import com.spotineil.core.model.sanitized
import com.spotineil.core.model.GestureAction
import com.spotineil.core.model.GestureConfig
import com.spotineil.core.model.GestureSlot
import com.spotineil.core.model.LibrarySort
import com.spotineil.core.model.TextColor
import com.spotineil.core.model.TextSize
import com.spotineil.core.model.ThemeMode
import com.spotineil.core.model.TransitionMode
import com.spotineil.core.model.UserSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Where the chosen language is stored. Pinned in [SettingsSeedDefaultsTest]: renaming it loses choices. */
internal val LANGUAGE_KEY = stringPreferencesKey("language")

/** Where the chosen theme is stored. Pinned in [SettingsSeedDefaultsTest]: renaming it loses choices. */
internal val THEME_KEY = stringPreferencesKey("theme_mode")

/** Settings → Appearance → Reduce motion. Absent means off. */
internal val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")

/** The picture or video chosen as the app background. Absent means the theme's own. */
internal val BACKGROUND_URI = stringPreferencesKey("background_uri")
internal val BACKGROUND_IS_VIDEO = booleanPreferencesKey("background_is_video")

/** The chosen cover style. Absent means the default (or the old on/off animation switch). */
internal val COVER_STYLE_KEY = stringPreferencesKey("cover_style")

/** The style in use before Immersive was turned on, so turning it off brings it back. */
internal val PREVIOUS_COVER_STYLE_KEY = stringPreferencesKey("cover_style_previous")

/** Whether Now playing shows the small player at the top once the cover scrolls away. Absent means on. */
internal val SHOW_COVER_AT_TOP_KEY = booleanPreferencesKey("show_cover_at_top_on_scroll")

/** The stored cover style, or null when none (or an unknown name from another version) is stored. */
internal fun MutablePreferences.storedCoverStyle(): CoverStyle? =
    this[COVER_STYLE_KEY]?.let { name -> CoverStyle.entries.firstOrNull { it.name == name } }

/**
 * Stores a newly chosen cover style. Choosing Immersive first remembers the style it replaces;
 * choosing anything else just stores it (the remembered one is kept until Immersive is picked again).
 */
internal fun MutablePreferences.applyCoverStyleChoice(style: CoverStyle) {
    val current = storedCoverStyle()
    if (style == CoverStyle.Immersive && current != null && current != CoverStyle.Immersive) {
        this[PREVIOUS_COVER_STYLE_KEY] = current.name
    }
    this[COVER_STYLE_KEY] = style.name
}

/**
 * The Settings → Appearance → Immersive cover switch. Turning it on stores Immersive (remembering
 * what was there); turning it off restores that remembered style, or Still when there is none.
 * Turning it off when Immersive is already off changes nothing.
 */
internal fun MutablePreferences.applyImmersiveCover(enabled: Boolean) {
    if (enabled) {
        applyCoverStyleChoice(CoverStyle.Immersive)
        return
    }
    if (storedCoverStyle() != CoverStyle.Immersive) return
    val previous = this[PREVIOUS_COVER_STYLE_KEY]
        ?.let { name -> CoverStyle.entries.firstOrNull { it.name == name } }
        ?.takeIf { it != CoverStyle.Immersive }
    this[COVER_STYLE_KEY] = (previous ?: CoverStyle.Still).name
}

/** Writes [language] only when this phone has never stored one; true when it wrote. */
internal fun MutablePreferences.setLanguageIfUnset(language: AppLanguage): Boolean {
    if (LANGUAGE_KEY in this) return false
    this[LANGUAGE_KEY] = language.name
    return true
}

interface SettingsRepository {
    val settings: Flow<UserSettings>
    suspend fun setThemeMode(mode: ThemeMode)

    /** Stores the picture or video the person picked as the app background; null clears it. */
    suspend fun setBackground(uri: String?, isVideo: Boolean)
    suspend fun setAccent(accent: AccentColor)
    suspend fun setTextSize(size: TextSize)
    suspend fun setFont(font: AppFont)
    suspend fun setTextColor(color: TextColor)
    suspend fun setDataSaver(enabled: Boolean)
    suspend fun setReduceMotion(enabled: Boolean)
    suspend fun setLanguage(language: AppLanguage)

    /**
     * A one-time default for a new install: writes [language] only when this phone has never
     * stored one. A chosen language, or one returned by the account backup, is never changed.
     *
     * @return true when it stored [language], false when a choice was already there.
     */
    suspend fun setLanguageIfUnset(language: AppLanguage): Boolean
    suspend fun setLibrarySort(sort: LibrarySort)
    suspend fun setLibraryGrid(grid: Boolean)
    suspend fun setGuestMode(enabled: Boolean)
    suspend fun setTransition(mode: TransitionMode)
    suspend fun setAudio(audio: com.spotineil.core.model.AudioSettings)
    suspend fun setDownloads(downloads: com.spotineil.core.model.DownloadSettings)
    suspend fun setDownloadsWifiOnly(enabled: Boolean)
    suspend fun setCoverStyle(style: com.spotineil.core.model.CoverStyle)
    suspend fun setAnimatedArtwork(enabled: Boolean)

    /**
     * The Immersive cover switch (Settings → Appearance). On stores [CoverStyle.Immersive],
     * remembering the style it replaces; off restores that style, or Still when there is none.
     */
    suspend fun setImmersiveCover(enabled: Boolean)

    /** Whether Now playing shows its small top player once the cover has scrolled away. */
    suspend fun setShowCoverAtTopOnScroll(enabled: Boolean)
    suspend fun setUseSystemColors(enabled: Boolean)
    suspend fun setVisualizerEnabled(enabled: Boolean)
    suspend fun setVisualizerStyle(style: com.spotineil.core.model.VisualizerStyle)
    suspend fun setLockScreenLyrics(enabled: Boolean)
    suspend fun setCrashLogsEnabled(enabled: Boolean)
    suspend fun setMiniPlayerDisplay(mode: com.spotineil.core.model.MiniPlayerDisplay)

    /** Where the floating mini player was left (fractions of its moving range); null clears it. */
    suspend fun setFloatingPlayerPosition(x: Float?, y: Float?)

    /** What one customizable player gesture does. */
    suspend fun setGesture(slot: GestureSlot, action: GestureAction)

    suspend fun setSkipIntro(enabled: Boolean)
    suspend fun setSkipOutro(enabled: Boolean)
    suspend fun setDefaultIntroSeconds(seconds: Int)
    suspend fun setDefaultOutroSeconds(seconds: Int)

    suspend fun setGoalsEnabled(enabled: Boolean)
    suspend fun setDailyGoalMinutes(minutes: Int)
    suspend fun setWeeklyGoalMinutes(minutes: Int)
    suspend fun setGoalRemindersEnabled(enabled: Boolean)
    suspend fun setGoalReminderTime(hour: Int, minute: Int)
    /** Restarts streak counting from now (the play log itself is kept). */
    suspend fun resetGoalStats()

    /** The whole lyrics-panel look at once (Settings → Appearance → Lyrics appearance). */
    suspend fun setLyricsAppearance(appearance: com.spotineil.core.model.LyricsAppearance)

    /** Which optional player buttons show, and their order. */
    suspend fun setPlayerButtons(layout: com.spotineil.core.model.PlayerButtonLayout)

    /** The playlist cleanup switches, all at once. */
    suspend fun setPlaylistCleanup(settings: com.spotineil.core.model.PlaylistCleanupSettings)

    /** Stamps the last cleanup scan time (drives the reminder badge). */
    suspend fun setCleanupLastScanAt(epochMs: Long)

    /** Equalizer curves the listener saved (or imported from another phone). */
    val eqPresets: Flow<List<SavedEqPreset>>
    suspend fun setEqPresets(presets: List<SavedEqPreset>)

    /** Volume cap in percent (one of 50, 60, 70, 80, 90, 100; 100 = off). */
    suspend fun setHearingCapPercent(percent: Int)
    suspend fun setHearingWarningEnabled(enabled: Boolean)

    /** Automatic backup to a local file (Settings → Data). Phone-only, not in the backup file. */
    suspend fun setAutoBackup(enabled: Boolean, uri: String?, intervalDays: Int)
    suspend fun setAutoBackupLastAt(epochMs: Long)
}

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    @ApplicationContext context: Context,
) : SettingsRepository {

    private val store = context.settingsDataStore

    override val settings: Flow<UserSettings> = store.data.map { p ->
        val defaults = UserSettings()
        UserSettings(
            themeMode = p[THEME_KEY].toEnum(defaults.themeMode),
            backgroundUri = p[BACKGROUND_URI],
            backgroundIsVideo = p[BACKGROUND_IS_VIDEO] ?: false,
            accent = p[ACCENT].toEnum(defaults.accent),
            textSize = p[TEXT_SIZE].toEnum(defaults.textSize),
            font = p[FONT].toEnum(defaults.font),
            textColor = p[TEXT_COLOR].toEnum(defaults.textColor),
            dataSaver = p[DATA_SAVER] ?: defaults.dataSaver,
            reduceMotion = p[REDUCE_MOTION] ?: defaults.reduceMotion,
            language = p[LANGUAGE_KEY].toEnum(defaults.language),
            librarySort = p[LIB_SORT].toEnum(defaults.librarySort),
            libraryGrid = p[LIB_GRID] ?: defaults.libraryGrid,
            guestMode = p[GUEST] ?: defaults.guestMode,
            transition = p[TRANSITION].toEnum(defaults.transition),
            audio = com.spotineil.core.model.AudioSettings(
                eqEnabled = p[EQ_ON] ?: false,
                eqPreset = p[EQ_PRESET].toEnum(com.spotineil.core.model.EqPreset.Flat),
                eqCustom = p[EQ_CUSTOM]?.split(",")?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 5 } ?: listOf(0, 0, 0, 0, 0),
                volumeLeveling = p[LEVELING] ?: false,
                skipSilence = p[SKIP_SILENCE] ?: false,
                podcastSpeed = p[PODCAST_SPEED]?.toFloatOrNull() ?: 1f,
                fadeInEnabled = p[FADE_IN_ON] ?: defaults.audio.fadeInEnabled,
                fadeOutEnabled = p[FADE_OUT_ON] ?: defaults.audio.fadeOutEnabled,
                fadeInSeconds = (p[FADE_IN_SECONDS] ?: defaults.audio.fadeInSeconds).coerceIn(1, 10),
                fadeOutSeconds = (p[FADE_OUT_SECONDS] ?: defaults.audio.fadeOutSeconds).coerceIn(1, 10),
                fadeOnResume = p[FADE_ON_RESUME] ?: defaults.audio.fadeOnResume,
                fadeOnSkip = p[FADE_ON_SKIP] ?: defaults.audio.fadeOnSkip,
                monoAudio = p[MONO_AUDIO] ?: defaults.audio.monoAudio,
                streamQuality = p[AUDIO_QUALITY].toEnum(defaults.audio.streamQuality),
            ),
            gestures = GestureConfig(
                doubleTapArtwork = p[GESTURE_DOUBLE_TAP_ARTWORK].toEnum(defaults.gestures.doubleTapArtwork),
                doubleTapRight = p[GESTURE_DOUBLE_TAP_RIGHT].toEnum(defaults.gestures.doubleTapRight),
                swipeUp = p[GESTURE_SWIPE_UP].toEnum(defaults.gestures.swipeUp),
                swipeDown = p[GESTURE_SWIPE_DOWN].toEnum(defaults.gestures.swipeDown),
                longPressArtwork = p[GESTURE_LONG_PRESS_ARTWORK].toEnum(defaults.gestures.longPressArtwork),
            ),
            skipIntroEnabled = p[SKIP_INTRO_ON] ?: defaults.skipIntroEnabled,
            skipOutroEnabled = p[SKIP_OUTRO_ON] ?: defaults.skipOutroEnabled,
            defaultIntroSeconds = (p[DEFAULT_INTRO_SECONDS] ?: defaults.defaultIntroSeconds).coerceIn(0, 600),
            defaultOutroSeconds = (p[DEFAULT_OUTRO_SECONDS] ?: defaults.defaultOutroSeconds).coerceIn(0, 600),
            goalsEnabled = p[GOALS_ON] ?: defaults.goalsEnabled,
            dailyGoalMinutes = (p[DAILY_GOAL_MINUTES] ?: defaults.dailyGoalMinutes).coerceIn(1, 1440),
            weeklyGoalMinutes = (p[WEEKLY_GOAL_MINUTES] ?: defaults.weeklyGoalMinutes).coerceIn(1, 10080),
            goalRemindersEnabled = p[GOAL_REMINDERS_ON] ?: defaults.goalRemindersEnabled,
            goalReminderHour = (p[GOAL_REMINDER_HOUR] ?: defaults.goalReminderHour).coerceIn(0, 23),
            goalReminderMinute = (p[GOAL_REMINDER_MINUTE] ?: defaults.goalReminderMinute).coerceIn(0, 59),
            goalsBaselineEpochMs = p[GOALS_BASELINE] ?: defaults.goalsBaselineEpochMs,
            lyricsAppearance = com.spotineil.core.model.LyricsAppearance(
                highlight = p[LYRICS_HIGHLIGHT].toEnum(defaults.lyricsAppearance.highlight),
                animation = p[LYRICS_ANIMATION].toEnum(defaults.lyricsAppearance.animation),
                background = p[LYRICS_BACKGROUND].toEnum(defaults.lyricsAppearance.background),
                shade = p[LYRICS_SHADE].toEnum(defaults.lyricsAppearance.shade),
                layout = p[LYRICS_LAYOUT].toEnum(defaults.lyricsAppearance.layout),
                font = p[LYRICS_FONT]?.takeIf { it != LYRICS_FONT_FOLLOW }
                    ?.let { name -> AppFont.entries.firstOrNull { it.name == name } },
                fontScale = (p[LYRICS_FONT_SCALE] ?: defaults.lyricsAppearance.fontScale).coerceIn(0.8f, 1.6f),
                weight = p[LYRICS_WEIGHT].toEnum(defaults.lyricsAppearance.weight),
                activeColor = p[LYRICS_ACTIVE_COLOR].toEnum(defaults.lyricsAppearance.activeColor),
                inactiveColor = p[LYRICS_INACTIVE_COLOR].toEnum(defaults.lyricsAppearance.inactiveColor),
            ),
            playlistCleanup = com.spotineil.core.model.PlaylistCleanupSettings(
                enabled = p[CLEANUP_ENABLED] ?: defaults.playlistCleanup.enabled,
                checkDuplicates = p[CLEANUP_CHECK_DUPLICATES] ?: defaults.playlistCleanup.checkDuplicates,
                checkUnavailable = p[CLEANUP_CHECK_UNAVAILABLE] ?: defaults.playlistCleanup.checkUnavailable,
                checkInactive = p[CLEANUP_CHECK_INACTIVE] ?: defaults.playlistCleanup.checkInactive,
                reminderFrequency = p[CLEANUP_REMINDER_FREQUENCY]
                    .toEnum(defaults.playlistCleanup.reminderFrequency),
                autoApplyDuplicates = p[CLEANUP_AUTO_APPLY] ?: defaults.playlistCleanup.autoApplyDuplicates,
            ),
            cleanupLastScanAt = p[CLEANUP_LAST_SCAN_AT] ?: defaults.cleanupLastScanAt,
            playerButtons = com.spotineil.core.model.PlayerButtonLayout(
                preset = p[PLAYER_BUTTONS_PRESET].toEnum(defaults.playerButtons.preset),
                hidden = p[PLAYER_BUTTONS_HIDDEN].toButtons().toSet(),
                bottomRowOrder = p[PLAYER_BUTTONS_ORDER].toButtons()
                    .filter { it in com.spotineil.core.model.PlayerButtonLayout.DEFAULT_BOTTOM_ROW_ORDER }
                    .ifEmpty { defaults.playerButtons.bottomRowOrder }
                    .let { saved ->
                        // Keep any button missing from an older saved order, at the end.
                        saved + com.spotineil.core.model.PlayerButtonLayout.DEFAULT_BOTTOM_ROW_ORDER
                            .filter { it !in saved }
                    },
            ),
            showCoverAtTopOnScroll = p[SHOW_COVER_AT_TOP_KEY] ?: defaults.showCoverAtTopOnScroll,
            // Before there were styles, the animation could only be switched off.
            coverStyle = p[COVER_STYLE_KEY].toEnum(
                if (p[ANIMATED_COVER] == false) com.spotineil.core.model.CoverStyle.Still else defaults.coverStyle,
            ),
            animatedArtwork = p[ANIMATED_ARTWORK] ?: defaults.animatedArtwork,
            useSystemColors = p[USE_SYSTEM_COLORS] ?: defaults.useSystemColors,
            visualizerEnabled = p[VISUALIZER] ?: defaults.visualizerEnabled,
            visualizerStyle = p[VISUALIZER_STYLE].toEnum(defaults.visualizerStyle),
            lockScreenLyrics = p[LOCK_SCREEN_LYRICS] ?: defaults.lockScreenLyrics,
            crashLogsEnabled = p[CRASH_LOGS] ?: defaults.crashLogsEnabled,
            miniPlayerDisplay = p[MINI_PLAYER_DISPLAY].toEnum(defaults.miniPlayerDisplay),
            hearingCapPercent = (p[HEARING_CAP_PERCENT] ?: defaults.hearingCapPercent)
                .takeIf { it in HEARING_CAP_CHOICES } ?: 100,
            hearingWarningEnabled = p[HEARING_WARNING_ENABLED] ?: defaults.hearingWarningEnabled,
            autoBackupEnabled = p[AUTO_BACKUP_ENABLED] ?: defaults.autoBackupEnabled,
            autoBackupUri = p[AUTO_BACKUP_URI],
            autoBackupIntervalDays = (p[AUTO_BACKUP_INTERVAL_DAYS] ?: defaults.autoBackupIntervalDays)
                .takeIf { it in AUTO_BACKUP_INTERVALS } ?: 7,
            autoBackupLastAt = p[AUTO_BACKUP_LAST_AT] ?: defaults.autoBackupLastAt,
            floatingPlayerX = p[FLOATING_PLAYER_X]?.takeIf { it.isFinite() },
            floatingPlayerY = p[FLOATING_PLAYER_Y]?.takeIf { it.isFinite() },
            downloads = com.spotineil.core.model.DownloadSettings(
                folderUri = p[DL_FOLDER_URI],
                folderName = p[DL_FOLDER_NAME],
                format = p[DL_FORMAT].toEnum(defaults.downloads.format),
                ask = p[DL_ASK] ?: defaults.downloads.ask,
                maxParallel = (p[DL_PARALLEL] ?: defaults.downloads.maxParallel).coerceIn(1, com.spotineil.core.model.DownloadSettings.MAX_PARALLEL),
                wifiOnly = p[DL_WIFI_ONLY] ?: defaults.downloads.wifiOnly,
                storageCapGb = p[DL_STORAGE_CAP] ?: defaults.downloads.storageCapGb,
                autoDownloadPodcasts = p[DL_AUTO_PODCASTS] ?: defaults.downloads.autoDownloadPodcasts,
                video = com.spotineil.core.model.VideoDownloadSettings(
                    quality = p[DL_VIDEO_QUALITY]?.takeIf { it in com.spotineil.core.model.VideoDownloadSettings.QUALITIES }
                        ?: defaults.downloads.video.quality,
                    format = p[DL_VIDEO_FORMAT].toEnum(defaults.downloads.video.format),
                    ask = p[DL_VIDEO_ASK] ?: defaults.downloads.video.ask,
                    folderUri = p[DL_VIDEO_FOLDER_URI],
                    folderName = p[DL_VIDEO_FOLDER_NAME],
                ),
            ),
        )
    }

    override suspend fun setGuestMode(enabled: Boolean) { store.edit { it[GUEST] = enabled } }
    override suspend fun setTransition(mode: TransitionMode) { store.edit { it[TRANSITION] = mode.name } }
    override suspend fun setAudio(audio: com.spotineil.core.model.AudioSettings) {
        store.edit {
            it[EQ_ON] = audio.eqEnabled
            it[EQ_PRESET] = audio.eqPreset.name
            it[EQ_CUSTOM] = audio.eqCustom.joinToString(",")
            it[LEVELING] = audio.volumeLeveling
            it[SKIP_SILENCE] = audio.skipSilence
            it[PODCAST_SPEED] = audio.podcastSpeed.toString()
            it[FADE_IN_ON] = audio.fadeInEnabled
            it[FADE_OUT_ON] = audio.fadeOutEnabled
            it[FADE_IN_SECONDS] = audio.fadeInSeconds.coerceIn(1, 10)
            it[FADE_OUT_SECONDS] = audio.fadeOutSeconds.coerceIn(1, 10)
            it[FADE_ON_RESUME] = audio.fadeOnResume
            it[FADE_ON_SKIP] = audio.fadeOnSkip
            it[MONO_AUDIO] = audio.monoAudio
            it[AUDIO_QUALITY] = audio.streamQuality.name
        }
    }

    override suspend fun setHearingCapPercent(percent: Int) {
        store.edit { it[HEARING_CAP_PERCENT] = if (percent in HEARING_CAP_CHOICES) percent else 100 }
    }

    override suspend fun setHearingWarningEnabled(enabled: Boolean) {
        store.edit { it[HEARING_WARNING_ENABLED] = enabled }
    }

    override suspend fun setAutoBackup(enabled: Boolean, uri: String?, intervalDays: Int) {
        store.edit {
            it[AUTO_BACKUP_ENABLED] = enabled
            if (uri == null) it.remove(AUTO_BACKUP_URI) else it[AUTO_BACKUP_URI] = uri
            it[AUTO_BACKUP_INTERVAL_DAYS] = if (intervalDays in AUTO_BACKUP_INTERVALS) intervalDays else 7
        }
    }

    override suspend fun setAutoBackupLastAt(epochMs: Long) {
        store.edit { it[AUTO_BACKUP_LAST_AT] = epochMs }
    }

    override suspend fun setSkipIntro(enabled: Boolean) { store.edit { it[SKIP_INTRO_ON] = enabled } }
    override suspend fun setSkipOutro(enabled: Boolean) { store.edit { it[SKIP_OUTRO_ON] = enabled } }
    override suspend fun setDefaultIntroSeconds(seconds: Int) {
        store.edit { it[DEFAULT_INTRO_SECONDS] = seconds.coerceIn(0, 600) }
    }

    override suspend fun setDefaultOutroSeconds(seconds: Int) {
        store.edit { it[DEFAULT_OUTRO_SECONDS] = seconds.coerceIn(0, 600) }
    }

    override suspend fun setGoalsEnabled(enabled: Boolean) { store.edit { it[GOALS_ON] = enabled } }
    override suspend fun setDailyGoalMinutes(minutes: Int) {
        store.edit { it[DAILY_GOAL_MINUTES] = minutes.coerceIn(1, 1440) }
    }

    override suspend fun setWeeklyGoalMinutes(minutes: Int) {
        store.edit { it[WEEKLY_GOAL_MINUTES] = minutes.coerceIn(1, 10080) }
    }

    override suspend fun setGoalRemindersEnabled(enabled: Boolean) { store.edit { it[GOAL_REMINDERS_ON] = enabled } }
    override suspend fun setGoalReminderTime(hour: Int, minute: Int) {
        store.edit {
            it[GOAL_REMINDER_HOUR] = hour.coerceIn(0, 23)
            it[GOAL_REMINDER_MINUTE] = minute.coerceIn(0, 59)
        }
    }

    override suspend fun resetGoalStats() {
        store.edit { it[GOALS_BASELINE] = System.currentTimeMillis() }
    }

    override suspend fun setLyricsAppearance(appearance: com.spotineil.core.model.LyricsAppearance) {
        store.edit {
            it[LYRICS_HIGHLIGHT] = appearance.highlight.name
            it[LYRICS_ANIMATION] = appearance.animation.name
            it[LYRICS_BACKGROUND] = appearance.background.name
            it[LYRICS_SHADE] = appearance.shade.name
            it[LYRICS_LAYOUT] = appearance.layout.name
            it[LYRICS_FONT] = appearance.font?.name ?: LYRICS_FONT_FOLLOW
            it[LYRICS_FONT_SCALE] = appearance.fontScale.coerceIn(0.8f, 1.6f)
            it[LYRICS_WEIGHT] = appearance.weight.name
            it[LYRICS_ACTIVE_COLOR] = appearance.activeColor.name
            it[LYRICS_INACTIVE_COLOR] = appearance.inactiveColor.name
        }
    }

    override suspend fun setPlaylistCleanup(settings: com.spotineil.core.model.PlaylistCleanupSettings) {
        store.edit {
            it[CLEANUP_ENABLED] = settings.enabled
            it[CLEANUP_CHECK_DUPLICATES] = settings.checkDuplicates
            it[CLEANUP_CHECK_UNAVAILABLE] = settings.checkUnavailable
            it[CLEANUP_CHECK_INACTIVE] = settings.checkInactive
            it[CLEANUP_REMINDER_FREQUENCY] = settings.reminderFrequency.name
            it[CLEANUP_AUTO_APPLY] = settings.autoApplyDuplicates
        }
    }

    override suspend fun setCleanupLastScanAt(epochMs: Long) {
        store.edit { it[CLEANUP_LAST_SCAN_AT] = epochMs }
    }

    override suspend fun setPlayerButtons(layout: com.spotineil.core.model.PlayerButtonLayout) {
        store.edit {
            it[PLAYER_BUTTONS_PRESET] = layout.preset.name
            it[PLAYER_BUTTONS_HIDDEN] = layout.hidden.joinToString(",") { button -> button.name }
            it[PLAYER_BUTTONS_ORDER] = layout.bottomRowOrder.joinToString(",") { button -> button.name }
        }
    }

    override suspend fun setGesture(slot: GestureSlot, action: GestureAction) {
        store.edit { prefs ->
            val key = when (slot) {
                GestureSlot.DoubleTapArtwork -> GESTURE_DOUBLE_TAP_ARTWORK
                GestureSlot.DoubleTapRight -> GESTURE_DOUBLE_TAP_RIGHT
                GestureSlot.SwipeUp -> GESTURE_SWIPE_UP
                GestureSlot.SwipeDown -> GESTURE_SWIPE_DOWN
                GestureSlot.LongPressArtwork -> GESTURE_LONG_PRESS_ARTWORK
            }
            prefs[key] = action.name
        }
    }

    override suspend fun setAnimatedArtwork(enabled: Boolean) { store.edit { it[ANIMATED_ARTWORK] = enabled } }

    override suspend fun setUseSystemColors(enabled: Boolean) { store.edit { it[USE_SYSTEM_COLORS] = enabled } }
    override suspend fun setVisualizerEnabled(enabled: Boolean) { store.edit { it[VISUALIZER] = enabled } }
    override suspend fun setVisualizerStyle(style: com.spotineil.core.model.VisualizerStyle) { store.edit { it[VISUALIZER_STYLE] = style.name } }

    override suspend fun setLockScreenLyrics(enabled: Boolean) { store.edit { it[LOCK_SCREEN_LYRICS] = enabled } }
    override suspend fun setCrashLogsEnabled(enabled: Boolean) { store.edit { it[CRASH_LOGS] = enabled } }

    override suspend fun setMiniPlayerDisplay(mode: com.spotineil.core.model.MiniPlayerDisplay) {
        store.edit { it[MINI_PLAYER_DISPLAY] = mode.name }
    }

    override suspend fun setFloatingPlayerPosition(x: Float?, y: Float?) {
        store.edit {
            if (x == null) it.remove(FLOATING_PLAYER_X) else it[FLOATING_PLAYER_X] = x.coerceIn(0f, 1f)
            if (y == null) it.remove(FLOATING_PLAYER_Y) else it[FLOATING_PLAYER_Y] = y.coerceIn(0f, 1f)
        }
    }

    override val eqPresets: Flow<List<SavedEqPreset>> = store.data.map { p ->
        p[EQ_SAVED]?.let { text -> EqPresetFile.decode(text) }.orEmpty()
    }

    override suspend fun setEqPresets(presets: List<SavedEqPreset>) {
        val clean = presets.mapNotNull { it.sanitized() }.distinctBy { it.name.lowercase() }
        store.edit { it[EQ_SAVED] = EqPresetFile.encode(clean) }
    }

    override suspend fun setCoverStyle(style: com.spotineil.core.model.CoverStyle) {
        store.edit { it.applyCoverStyleChoice(style) }
    }

    override suspend fun setImmersiveCover(enabled: Boolean) {
        store.edit { it.applyImmersiveCover(enabled) }
    }

    override suspend fun setShowCoverAtTopOnScroll(enabled: Boolean) {
        store.edit { it[SHOW_COVER_AT_TOP_KEY] = enabled }
    }

    override suspend fun setDownloads(downloads: com.spotineil.core.model.DownloadSettings) {
        store.edit {
            it[DL_FORMAT] = downloads.format.name
            it[DL_ASK] = downloads.ask
            it[DL_PARALLEL] = downloads.maxParallel.coerceIn(1, com.spotineil.core.model.DownloadSettings.MAX_PARALLEL)
            downloads.folderUri?.let { uri -> it[DL_FOLDER_URI] = uri } ?: it.remove(DL_FOLDER_URI)
            downloads.folderName?.let { name -> it[DL_FOLDER_NAME] = name } ?: it.remove(DL_FOLDER_NAME)
            it[DL_WIFI_ONLY] = downloads.wifiOnly
            it[DL_STORAGE_CAP] = downloads.storageCapGb
            it[DL_AUTO_PODCASTS] = downloads.autoDownloadPodcasts
            val video = downloads.video
            it[DL_VIDEO_QUALITY] = video.quality
            it[DL_VIDEO_FORMAT] = video.format.name
            it[DL_VIDEO_ASK] = video.ask
            video.folderUri?.let { uri -> it[DL_VIDEO_FOLDER_URI] = uri } ?: it.remove(DL_VIDEO_FOLDER_URI)
            video.folderName?.let { name -> it[DL_VIDEO_FOLDER_NAME] = name } ?: it.remove(DL_VIDEO_FOLDER_NAME)
        }
    }

    override suspend fun setDownloadsWifiOnly(enabled: Boolean) {
        store.edit { it[DL_WIFI_ONLY] = enabled }
    }

    override suspend fun setThemeMode(mode: ThemeMode) { store.edit { it[THEME_KEY] = mode.name } }
    override suspend fun setBackground(uri: String?, isVideo: Boolean) {
        store.edit { p ->
            if (uri == null) {
                p.remove(BACKGROUND_URI)
                p.remove(BACKGROUND_IS_VIDEO)
            } else {
                p[BACKGROUND_URI] = uri
                p[BACKGROUND_IS_VIDEO] = isVideo
            }
        }
    }
    override suspend fun setAccent(accent: AccentColor) { store.edit { it[ACCENT] = accent.name } }
    override suspend fun setTextSize(size: TextSize) { store.edit { it[TEXT_SIZE] = size.name } }
    override suspend fun setFont(font: AppFont) { store.edit { it[FONT] = font.name } }
    override suspend fun setTextColor(color: TextColor) { store.edit { it[TEXT_COLOR] = color.name } }
    override suspend fun setDataSaver(enabled: Boolean) { store.edit { it[DATA_SAVER] = enabled } }
    override suspend fun setReduceMotion(enabled: Boolean) { store.edit { it[REDUCE_MOTION] = enabled } }
    override suspend fun setLanguage(language: AppLanguage) { store.edit { it[LANGUAGE_KEY] = language.name } }
    override suspend fun setLanguageIfUnset(language: AppLanguage): Boolean {
        var wrote = false
        store.edit { wrote = it.setLanguageIfUnset(language) }
        return wrote
    }
    override suspend fun setLibrarySort(sort: LibrarySort) { store.edit { it[LIB_SORT] = sort.name } }
    override suspend fun setLibraryGrid(grid: Boolean) { store.edit { it[LIB_GRID] = grid } }

    private fun String?.toButtons(): List<com.spotineil.core.model.PlayerButtonKey> =
        this?.split(",")?.mapNotNull { name ->
            com.spotineil.core.model.PlayerButtonKey.entries.firstOrNull { it.name == name.trim() }
        }.orEmpty()

    private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
        this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    private companion object {
        val ACCENT = stringPreferencesKey("accent")
        val TEXT_SIZE = stringPreferencesKey("text_size")
        val FONT = stringPreferencesKey("font")
        val TEXT_COLOR = stringPreferencesKey("text_color")
        val DATA_SAVER = booleanPreferencesKey("data_saver")
        val LIB_SORT = stringPreferencesKey("library_sort")
        val LIB_GRID = booleanPreferencesKey("library_grid")
        val GUEST = booleanPreferencesKey("guest_mode")
        val TRANSITION = stringPreferencesKey("transition")
        val EQ_ON = booleanPreferencesKey("eq_on")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_CUSTOM = stringPreferencesKey("eq_custom")
        val LEVELING = booleanPreferencesKey("volume_leveling")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val PODCAST_SPEED = stringPreferencesKey("podcast_speed")
        val DL_FORMAT = stringPreferencesKey("download_format")
        val DL_ASK = booleanPreferencesKey("download_ask")
        val DL_VIDEO_ASK = booleanPreferencesKey("download_video_ask")
        val ANIMATED_COVER = booleanPreferencesKey("animated_cover")
        val ANIMATED_ARTWORK = booleanPreferencesKey("animated_artwork")
        val USE_SYSTEM_COLORS = booleanPreferencesKey("use_system_colors")
        val VISUALIZER = booleanPreferencesKey("visualizer_enabled")
        val VISUALIZER_STYLE = stringPreferencesKey("visualizer_style")
        val LOCK_SCREEN_LYRICS = booleanPreferencesKey("lock_screen_lyrics")
        val CRASH_LOGS = booleanPreferencesKey("crash_logs")
        val FADE_IN_ON = booleanPreferencesKey("fade_in_enabled")
        val FADE_OUT_ON = booleanPreferencesKey("fade_out_enabled")
        val FADE_IN_SECONDS = intPreferencesKey("fade_in_seconds")
        val FADE_OUT_SECONDS = intPreferencesKey("fade_out_seconds")
        val FADE_ON_RESUME = booleanPreferencesKey("fade_on_resume")
        val FADE_ON_SKIP = booleanPreferencesKey("fade_on_skip")
        val MONO_AUDIO = booleanPreferencesKey("mono_audio")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val HEARING_CAP_PERCENT = intPreferencesKey("hearing_cap_percent")
        val HEARING_WARNING_ENABLED = booleanPreferencesKey("hearing_warning_enabled")
        val HEARING_CAP_CHOICES = setOf(50, 60, 70, 80, 90, 100)
        val AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val AUTO_BACKUP_URI = stringPreferencesKey("auto_backup_uri")
        val AUTO_BACKUP_INTERVAL_DAYS = intPreferencesKey("auto_backup_interval_days")
        val AUTO_BACKUP_LAST_AT = longPreferencesKey("auto_backup_last_at")
        val AUTO_BACKUP_INTERVALS = setOf(1, 7, 30)
        val GESTURE_DOUBLE_TAP_ARTWORK = stringPreferencesKey("gesture_double_tap_artwork")
        val GESTURE_DOUBLE_TAP_RIGHT = stringPreferencesKey("gesture_double_tap_right")
        val GESTURE_SWIPE_UP = stringPreferencesKey("gesture_swipe_up")
        val GESTURE_SWIPE_DOWN = stringPreferencesKey("gesture_swipe_down")
        val GESTURE_LONG_PRESS_ARTWORK = stringPreferencesKey("gesture_long_press_artwork")
        val SKIP_INTRO_ON = booleanPreferencesKey("skip_intro_enabled")
        val SKIP_OUTRO_ON = booleanPreferencesKey("skip_outro_enabled")
        val DEFAULT_INTRO_SECONDS = intPreferencesKey("default_intro_seconds")
        val DEFAULT_OUTRO_SECONDS = intPreferencesKey("default_outro_seconds")
        val GOALS_ON = booleanPreferencesKey("goals_enabled")
        val DAILY_GOAL_MINUTES = intPreferencesKey("daily_goal_minutes")
        val WEEKLY_GOAL_MINUTES = intPreferencesKey("weekly_goal_minutes")
        val GOAL_REMINDERS_ON = booleanPreferencesKey("goal_reminders_enabled")
        val GOAL_REMINDER_HOUR = intPreferencesKey("goal_reminder_hour")
        val GOAL_REMINDER_MINUTE = intPreferencesKey("goal_reminder_minute")
        val GOALS_BASELINE = longPreferencesKey("goals_baseline_epoch_ms")
        val LYRICS_HIGHLIGHT = stringPreferencesKey("lyrics_highlight")
        val LYRICS_ANIMATION = stringPreferencesKey("lyrics_animation")
        val LYRICS_BACKGROUND = stringPreferencesKey("lyrics_background")
        val LYRICS_SHADE = stringPreferencesKey("lyrics_shade")
        val LYRICS_LAYOUT = stringPreferencesKey("lyrics_layout")
        val LYRICS_FONT = stringPreferencesKey("lyrics_font")
        val LYRICS_FONT_SCALE = floatPreferencesKey("lyrics_font_scale")
        val LYRICS_WEIGHT = stringPreferencesKey("lyrics_weight")
        val LYRICS_ACTIVE_COLOR = stringPreferencesKey("lyrics_active_color")
        val LYRICS_INACTIVE_COLOR = stringPreferencesKey("lyrics_inactive_color")
        const val LYRICS_FONT_FOLLOW = "FOLLOW"
        val PLAYER_BUTTONS_PRESET = stringPreferencesKey("player_buttons_preset")
        val PLAYER_BUTTONS_HIDDEN = stringPreferencesKey("player_buttons_hidden")
        val PLAYER_BUTTONS_ORDER = stringPreferencesKey("player_buttons_order")
        val CLEANUP_ENABLED = booleanPreferencesKey("cleanup_enabled")
        val CLEANUP_CHECK_DUPLICATES = booleanPreferencesKey("cleanup_check_duplicates")
        val CLEANUP_CHECK_UNAVAILABLE = booleanPreferencesKey("cleanup_check_unavailable")
        val CLEANUP_CHECK_INACTIVE = booleanPreferencesKey("cleanup_check_inactive")
        val CLEANUP_REMINDER_FREQUENCY = stringPreferencesKey("cleanup_reminder_frequency")
        val CLEANUP_AUTO_APPLY = booleanPreferencesKey("cleanup_auto_apply")
        val CLEANUP_LAST_SCAN_AT = longPreferencesKey("cleanup_last_scan_at")
        val MINI_PLAYER_DISPLAY = stringPreferencesKey("mini_player_display")
        val FLOATING_PLAYER_X = floatPreferencesKey("floating_player_x")
        val FLOATING_PLAYER_Y = floatPreferencesKey("floating_player_y")
        val EQ_SAVED = stringPreferencesKey("eq_saved_presets")
        val DL_FOLDER_URI = stringPreferencesKey("download_folder_uri")
        val DL_FOLDER_NAME = stringPreferencesKey("download_folder_name")
        val DL_VIDEO_QUALITY = androidx.datastore.preferences.core.intPreferencesKey("download_video_quality")
        val DL_VIDEO_FORMAT = stringPreferencesKey("download_video_format")
        val DL_VIDEO_FOLDER_URI = stringPreferencesKey("download_video_folder_uri")
        val DL_VIDEO_FOLDER_NAME = stringPreferencesKey("download_video_folder_name")
        val DL_PARALLEL = androidx.datastore.preferences.core.intPreferencesKey("download_parallel")
        val DL_WIFI_ONLY = booleanPreferencesKey("download_wifi_only")
        val DL_STORAGE_CAP = androidx.datastore.preferences.core.intPreferencesKey("download_storage_cap_gb")
        val DL_AUTO_PODCASTS = booleanPreferencesKey("download_auto_podcasts")
    }
}
