package com.spotineil.core.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.spotineil.core.model.AccentColor
import com.spotineil.core.model.AppFont
import com.spotineil.core.model.AppLanguage
import com.spotineil.core.model.EqPresetFile
import com.spotineil.core.model.SavedEqPreset
import com.spotineil.core.model.sanitized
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

interface SettingsRepository {
    val settings: Flow<UserSettings>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setAccent(accent: AccentColor)
    suspend fun setTextSize(size: TextSize)
    suspend fun setFont(font: AppFont)
    suspend fun setTextColor(color: TextColor)
    suspend fun setDataSaver(enabled: Boolean)
    suspend fun setLanguage(language: AppLanguage)
    suspend fun setLibrarySort(sort: LibrarySort)
    suspend fun setLibraryGrid(grid: Boolean)
    suspend fun setGuestMode(enabled: Boolean)
    suspend fun setTransition(mode: TransitionMode)
    suspend fun setAudio(audio: com.spotineil.core.model.AudioSettings)
    suspend fun setDownloads(downloads: com.spotineil.core.model.DownloadSettings)
    suspend fun setDownloadsWifiOnly(enabled: Boolean)
    suspend fun setCoverStyle(style: com.spotineil.core.model.CoverStyle)
    suspend fun setAnimatedArtwork(enabled: Boolean)
    suspend fun setUseSystemColors(enabled: Boolean)
    suspend fun setVisualizerEnabled(enabled: Boolean)
    suspend fun setVisualizerStyle(style: com.spotineil.core.model.VisualizerStyle)
    suspend fun setLockScreenLyrics(enabled: Boolean)
    suspend fun setCrashLogsEnabled(enabled: Boolean)

    /** Equalizer curves the listener saved (or imported from another phone). */
    val eqPresets: Flow<List<SavedEqPreset>>
    suspend fun setEqPresets(presets: List<SavedEqPreset>)
}

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    @ApplicationContext context: Context,
) : SettingsRepository {

    private val store = context.settingsDataStore

    override val settings: Flow<UserSettings> = store.data.map { p ->
        val defaults = UserSettings()
        UserSettings(
            themeMode = p[THEME].toEnum(defaults.themeMode),
            accent = p[ACCENT].toEnum(defaults.accent),
            textSize = p[TEXT_SIZE].toEnum(defaults.textSize),
            font = p[FONT].toEnum(defaults.font),
            textColor = p[TEXT_COLOR].toEnum(defaults.textColor),
            dataSaver = p[DATA_SAVER] ?: defaults.dataSaver,
            language = p[LANGUAGE].toEnum(defaults.language),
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
            ),
            // Before there were styles, the animation could only be switched off.
            coverStyle = p[COVER_STYLE].toEnum(
                if (p[ANIMATED_COVER] == false) com.spotineil.core.model.CoverStyle.Still else defaults.coverStyle,
            ),
            animatedArtwork = p[ANIMATED_ARTWORK] ?: defaults.animatedArtwork,
            useSystemColors = p[USE_SYSTEM_COLORS] ?: defaults.useSystemColors,
            visualizerEnabled = p[VISUALIZER] ?: defaults.visualizerEnabled,
            visualizerStyle = p[VISUALIZER_STYLE].toEnum(defaults.visualizerStyle),
            lockScreenLyrics = p[LOCK_SCREEN_LYRICS] ?: defaults.lockScreenLyrics,
            crashLogsEnabled = p[CRASH_LOGS] ?: defaults.crashLogsEnabled,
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
        }
    }

    override suspend fun setAnimatedArtwork(enabled: Boolean) { store.edit { it[ANIMATED_ARTWORK] = enabled } }

    override suspend fun setUseSystemColors(enabled: Boolean) { store.edit { it[USE_SYSTEM_COLORS] = enabled } }
    override suspend fun setVisualizerEnabled(enabled: Boolean) { store.edit { it[VISUALIZER] = enabled } }
    override suspend fun setVisualizerStyle(style: com.spotineil.core.model.VisualizerStyle) { store.edit { it[VISUALIZER_STYLE] = style.name } }

    override suspend fun setLockScreenLyrics(enabled: Boolean) { store.edit { it[LOCK_SCREEN_LYRICS] = enabled } }
    override suspend fun setCrashLogsEnabled(enabled: Boolean) { store.edit { it[CRASH_LOGS] = enabled } }

    override val eqPresets: Flow<List<SavedEqPreset>> = store.data.map { p ->
        p[EQ_SAVED]?.let { text -> EqPresetFile.decode(text) }.orEmpty()
    }

    override suspend fun setEqPresets(presets: List<SavedEqPreset>) {
        val clean = presets.mapNotNull { it.sanitized() }.distinctBy { it.name.lowercase() }
        store.edit { it[EQ_SAVED] = EqPresetFile.encode(clean) }
    }

    override suspend fun setCoverStyle(style: com.spotineil.core.model.CoverStyle) { store.edit { it[COVER_STYLE] = style.name } }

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

    override suspend fun setThemeMode(mode: ThemeMode) { store.edit { it[THEME] = mode.name } }
    override suspend fun setAccent(accent: AccentColor) { store.edit { it[ACCENT] = accent.name } }
    override suspend fun setTextSize(size: TextSize) { store.edit { it[TEXT_SIZE] = size.name } }
    override suspend fun setFont(font: AppFont) { store.edit { it[FONT] = font.name } }
    override suspend fun setTextColor(color: TextColor) { store.edit { it[TEXT_COLOR] = color.name } }
    override suspend fun setDataSaver(enabled: Boolean) { store.edit { it[DATA_SAVER] = enabled } }
    override suspend fun setLanguage(language: AppLanguage) { store.edit { it[LANGUAGE] = language.name } }
    override suspend fun setLibrarySort(sort: LibrarySort) { store.edit { it[LIB_SORT] = sort.name } }
    override suspend fun setLibraryGrid(grid: Boolean) { store.edit { it[LIB_GRID] = grid } }

    private inline fun <reified E : Enum<E>> String?.toEnum(default: E): E =
        this?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

    private companion object {
        val THEME = stringPreferencesKey("theme_mode")
        val ACCENT = stringPreferencesKey("accent")
        val TEXT_SIZE = stringPreferencesKey("text_size")
        val FONT = stringPreferencesKey("font")
        val TEXT_COLOR = stringPreferencesKey("text_color")
        val DATA_SAVER = booleanPreferencesKey("data_saver")
        val LANGUAGE = stringPreferencesKey("language")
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
        val COVER_STYLE = stringPreferencesKey("cover_style")
        val ANIMATED_ARTWORK = booleanPreferencesKey("animated_artwork")
        val USE_SYSTEM_COLORS = booleanPreferencesKey("use_system_colors")
        val VISUALIZER = booleanPreferencesKey("visualizer_enabled")
        val VISUALIZER_STYLE = stringPreferencesKey("visualizer_style")
        val LOCK_SCREEN_LYRICS = booleanPreferencesKey("lock_screen_lyrics")
        val CRASH_LOGS = booleanPreferencesKey("crash_logs")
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
