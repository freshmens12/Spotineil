package com.spotineil.feature.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.spotineil.core.common.SpotifyAppConfig
import com.spotineil.core.data.maintenance.CacheManager
import com.spotineil.core.data.repository.AuthRepository
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.data.spotifyweb.SpotifyWebAuth
import com.spotineil.core.model.AccentColor
import com.spotineil.core.model.AppLanguage
import com.spotineil.core.model.EqPresetFile
import com.spotineil.core.model.SavedEqPreset
import com.spotineil.core.model.sanitized
import com.spotineil.core.model.ThemeMode
import com.spotineil.core.model.TransitionMode
import com.spotineil.core.model.UserSettings
import com.spotineil.core.player.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val downloader: com.spotineil.core.player.youtube.YouTubeDownloader,
    private val spotifyWeb: SpotifyWebAuth,
    private val backup: com.spotineil.core.data.repository.BackupRepository,
    private val auth: AuthRepository,
    private val cacheManager: CacheManager,
    private val player: PlaybackController,
    config: SpotifyAppConfig,
    private val skipSegments: com.spotineil.core.data.repository.SkipSegmentsRepository,
    private val autoplayBlockRepo: com.spotineil.core.data.repository.AutoplayBlockRepository,
) : ViewModel() {

    /** Artists and songs hidden from radio and the automatic queue. */
    val autoplayBlocks: StateFlow<List<com.spotineil.core.model.AutoplayBlock>> = autoplayBlockRepo.blocks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun unblockAutoplay(block: com.spotineil.core.model.AutoplayBlock) = viewModelScope.launch { autoplayBlockRepo.unblock(block) }

    fun clearAutoplayBlocks() = viewModelScope.launch { autoplayBlockRepo.clear() }

    /** Every saved per-song intro/outro skip setting, for Settings → Playback → Manage saved. */
    val savedSkipSegments: StateFlow<Map<String, com.spotineil.core.model.SkipSegment>> =
        skipSegments.segments.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun deleteSkipSegment(mediaId: String) = viewModelScope.launch { skipSegments.clear(mediaId) }

    val appVersion: String = config.appVersion

    val spotifyConnected: StateFlow<Boolean> = spotifyWeb.connected
    val spotifyName: StateFlow<String?> = spotifyWeb.accountName
    fun disconnectSpotify() = spotifyWeb.disconnect()

    private val _backupMessage = MutableSharedFlow<String>(extraBufferCapacity = 2)
    /** Result of a backup or restore, shown as a message. */
    val backupMessage: SharedFlow<String> = _backupMessage.asSharedFlow()

    fun exportBackup(target: android.net.Uri) = viewModelScope.launch {
        _backupMessage.tryEmit(
            runCatching { backup.export(target, appVersion) }
                .fold({ context.getString(R.string.settings_backup_done) }, { context.getString(R.string.settings_backup_failed) }),
        )
    }

    fun restoreBackup(source: android.net.Uri) = viewModelScope.launch {
        _backupMessage.tryEmit(
            runCatching { backup.restore(source) }
                .fold({ context.getString(R.string.settings_restore_done, it.liked, it.playlists) }, { context.getString(R.string.settings_restore_failed) }),
        )
    }

    /** Bumped by [retryLoad] to read the saved settings again after a failed read. */
    private val reload = MutableStateFlow(0)
    private val _loaded = MutableStateFlow(false)

    /** True after the saved settings were read once; Settings shows a loading state until then. */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()
    private val _loadFailed = MutableStateFlow(false)
    val loadFailed: StateFlow<Boolean> = _loadFailed.asStateFlow()

    // Eagerly, so the saved values are already in memory when Settings opens (first frame is right).
    val state: StateFlow<UserSettings> = reload
        .flatMapLatest {
            settings.settings
                .onEach {
                    _loaded.value = true
                    _loadFailed.value = false
                }
                .catch {
                    _loadFailed.value = true
                    emit(UserSettings())
                }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserSettings())

    /** Reads the saved settings again after the screen showed that they could not be loaded. */
    fun retryLoad() {
        _loaded.value = false
        _loadFailed.value = false
        reload.value++
    }

    /** The equalizer curves saved on this phone. */
    val eqPresets: StateFlow<List<SavedEqPreset>> = settings.eqPresets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Saves the curve in use under [name]; a name that exists is replaced. */
    fun saveEqPreset(name: String) = viewModelScope.launch {
        val preset = SavedEqPreset(name, state.value.audio.gains).sanitized() ?: return@launch
        settings.setEqPresets(eqPresets.value.filterNot { it.name.equals(preset.name, true) } + preset)
    }

    fun deleteEqPreset(name: String) = viewModelScope.launch {
        settings.setEqPresets(eqPresets.value.filterNot { it.name == name })
    }

    /** Writes the saved curves (plus the one in use) to a small JSON file. */
    fun exportEqPresets(target: android.net.Uri) = viewModelScope.launch {
        val current = SavedEqPreset(context.getString(R.string.eq_custom), state.value.audio.gains).sanitized()
        val all = (eqPresets.value + listOfNotNull(current)).distinctBy { it.name.lowercase() }
        _backupMessage.tryEmit(
            runCatching {
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(target, "wt") ?: error("Cannot write the file")
                    out.use { it.write(EqPresetFile.encode(all).encodeToByteArray()) }
                }
            }.fold({ context.getString(R.string.eq_export_done) }, { context.getString(R.string.eq_export_failed) }),
        )
    }

    /** Reads curves from a presets file; curves already here are kept. */
    fun importEqPresets(source: android.net.Uri) = viewModelScope.launch {
        val text = runCatching {
            withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(source)?.use { it.readBytes().decodeToString() }
                    ?: error("Cannot read the file")
            }
        }.getOrNull()
        val imported = text?.let { EqPresetFile.decode(it) }
        if (imported.isNullOrEmpty()) {
            _backupMessage.tryEmit(context.getString(R.string.eq_import_failed))
            return@launch
        }
        settings.setEqPresets(
            eqPresets.value.filterNot { old -> imported.any { it.name.equals(old.name, true) } } + imported,
        )
        _backupMessage.tryEmit(context.getString(R.string.eq_import_done, imported.size))
    }

    private val _cacheCleared = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val cacheCleared: SharedFlow<Unit> = _cacheCleared.asSharedFlow()

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { settings.setThemeMode(mode) }

    /** Stores the picture or video chosen behind the app; null removes it. */
    fun setBackground(uri: String?, isVideo: Boolean) = viewModelScope.launch { settings.setBackground(uri, isVideo) }
    fun setAccent(accent: AccentColor) = viewModelScope.launch { settings.setAccent(accent) }
    fun setTextSize(size: com.spotineil.core.model.TextSize) = viewModelScope.launch { settings.setTextSize(size) }
    fun setFont(font: com.spotineil.core.model.AppFont) = viewModelScope.launch { settings.setFont(font) }
    fun setTextColor(color: com.spotineil.core.model.TextColor) = viewModelScope.launch { settings.setTextColor(color) }
    fun setDataSaver(enabled: Boolean) = viewModelScope.launch { settings.setDataSaver(enabled) }
    fun setReduceMotion(enabled: Boolean) = viewModelScope.launch { settings.setReduceMotion(enabled) }
    fun setLanguage(language: AppLanguage) = viewModelScope.launch { settings.setLanguage(language) }
    fun setTransition(mode: TransitionMode) = viewModelScope.launch { settings.setTransition(mode) }

    fun setMiniPlayerDisplay(mode: com.spotineil.core.model.MiniPlayerDisplay) =
        viewModelScope.launch { settings.setMiniPlayerDisplay(mode) }

    private fun updateAudio(transform: (com.spotineil.core.model.AudioSettings) -> com.spotineil.core.model.AudioSettings) =
        viewModelScope.launch { settings.setAudio(transform(state.value.audio)) }

    fun setFadeInEnabled(enabled: Boolean) = updateAudio { it.copy(fadeInEnabled = enabled) }
    fun setFadeOutEnabled(enabled: Boolean) = updateAudio { it.copy(fadeOutEnabled = enabled) }
    fun setFadeInSeconds(seconds: Int) = updateAudio { it.copy(fadeInSeconds = seconds.coerceIn(1, 10)) }
    fun setFadeOutSeconds(seconds: Int) = updateAudio { it.copy(fadeOutSeconds = seconds.coerceIn(1, 10)) }
    fun setFadeOnResume(enabled: Boolean) = updateAudio { it.copy(fadeOnResume = enabled) }
    fun setFadeOnSkip(enabled: Boolean) = updateAudio { it.copy(fadeOnSkip = enabled) }
    fun setMonoAudio(enabled: Boolean) = updateAudio { it.copy(monoAudio = enabled) }
    fun setAudioQuality(quality: com.spotineil.core.model.AudioStreamQuality) = updateAudio { it.copy(streamQuality = quality) }

    fun setHearingCapPercent(percent: Int) = viewModelScope.launch { settings.setHearingCapPercent(percent) }
    fun setHearingWarningEnabled(enabled: Boolean) = viewModelScope.launch { settings.setHearingWarningEnabled(enabled) }

    /** Automatic local-file backup (Settings → Data). The alarm follows the saved settings. */
    fun setAutoBackupEnabled(enabled: Boolean) = viewModelScope.launch {
        val current = state.value
        settings.setAutoBackup(enabled, current.autoBackupUri, current.autoBackupIntervalDays)
    }

    fun setAutoBackupFile(uri: android.net.Uri) = viewModelScope.launch {
        val current = state.value
        settings.setAutoBackup(true, uri.toString(), current.autoBackupIntervalDays)
    }

    fun setAutoBackupInterval(days: Int) = viewModelScope.launch {
        val current = state.value
        settings.setAutoBackup(current.autoBackupEnabled, current.autoBackupUri, days)
    }

    /** Writes the backup to the chosen file now and stamps the time. */
    fun backupNow() = viewModelScope.launch {
        val uri = state.value.autoBackupUri?.let(android.net.Uri::parse)
        if (uri == null) {
            _backupMessage.tryEmit(context.getString(R.string.settings_backup_failed))
            return@launch
        }
        val ok = runCatching { backup.export(uri, appVersion) }.isSuccess
        if (ok) settings.setAutoBackupLastAt(System.currentTimeMillis())
        _backupMessage.tryEmit(
            context.getString(if (ok) R.string.settings_backup_done else R.string.settings_backup_failed),
        )
    }

    fun setGesture(slot: com.spotineil.core.model.GestureSlot, action: com.spotineil.core.model.GestureAction) =
        viewModelScope.launch { settings.setGesture(slot, action) }

    fun setSkipIntro(enabled: Boolean) = viewModelScope.launch { settings.setSkipIntro(enabled) }
    fun setSkipOutro(enabled: Boolean) = viewModelScope.launch { settings.setSkipOutro(enabled) }
    fun setDefaultIntroSeconds(seconds: Int) = viewModelScope.launch { settings.setDefaultIntroSeconds(seconds) }
    fun setDefaultOutroSeconds(seconds: Int) = viewModelScope.launch { settings.setDefaultOutroSeconds(seconds) }

    fun setGoalsEnabled(enabled: Boolean) = viewModelScope.launch { settings.setGoalsEnabled(enabled) }
    fun setDailyGoalMinutes(minutes: Int) = viewModelScope.launch { settings.setDailyGoalMinutes(minutes) }
    fun setWeeklyGoalMinutes(minutes: Int) = viewModelScope.launch { settings.setWeeklyGoalMinutes(minutes) }
    fun setGoalRemindersEnabled(enabled: Boolean) = viewModelScope.launch { settings.setGoalRemindersEnabled(enabled) }
    fun setGoalReminderTime(hour: Int, minute: Int) = viewModelScope.launch { settings.setGoalReminderTime(hour, minute) }
    fun resetGoalStats() = viewModelScope.launch { settings.resetGoalStats() }

    fun updateLyricsAppearance(
        transform: (com.spotineil.core.model.LyricsAppearance) -> com.spotineil.core.model.LyricsAppearance,
    ) = viewModelScope.launch { settings.setLyricsAppearance(transform(state.value.lyricsAppearance)) }

    fun resetLyricsAppearance() =
        viewModelScope.launch { settings.setLyricsAppearance(com.spotineil.core.model.LyricsAppearance()) }

    private fun updateCleanup(
        transform: (com.spotineil.core.model.PlaylistCleanupSettings) -> com.spotineil.core.model.PlaylistCleanupSettings,
    ) = viewModelScope.launch { settings.setPlaylistCleanup(transform(state.value.playlistCleanup)) }

    fun setCleanupEnabled(enabled: Boolean) = updateCleanup { it.copy(enabled = enabled) }
    fun setCleanupCheckDuplicates(enabled: Boolean) = updateCleanup { it.copy(checkDuplicates = enabled) }
    fun setCleanupCheckUnavailable(enabled: Boolean) = updateCleanup { it.copy(checkUnavailable = enabled) }
    fun setCleanupCheckInactive(enabled: Boolean) = updateCleanup { it.copy(checkInactive = enabled) }
    fun setCleanupFrequency(frequency: com.spotineil.core.model.CleanupReminderFrequency) =
        updateCleanup { it.copy(reminderFrequency = frequency) }
    fun setCleanupAutoApply(enabled: Boolean) = updateCleanup { it.copy(autoApplyDuplicates = enabled) }

    fun setPlayerButtonsLayout(layout: com.spotineil.core.model.PlayerButtonLayout) =
        viewModelScope.launch { settings.setPlayerButtons(layout) }

    fun applyPlayerButtonPreset(preset: com.spotineil.core.model.PlayerButtonPreset) {
        val current = state.value.playerButtons
        setPlayerButtonsLayout(com.spotineil.core.model.PlayerButtonLayout.forPreset(preset, current))
    }

    /** Shows or hides one optional player button; manual changes switch the preset to Custom. */
    fun setPlayerButtonHidden(button: com.spotineil.core.model.PlayerButtonKey, hidden: Boolean) {
        val current = state.value.playerButtons
        val nextHidden = if (hidden) current.hidden + button else current.hidden - button
        setPlayerButtonsLayout(
            current.copy(preset = com.spotineil.core.model.PlayerButtonPreset.Custom, hidden = nextHidden),
        )
    }

    /** Moves one bottom-row button to a new position in the order. */
    /** Saves the bottom row's whole new order (the screen keeps its own copy while dragging). */
    fun setBottomButtonOrder(order: List<com.spotineil.core.model.PlayerButtonKey>) {
        val current = state.value.playerButtons
        setPlayerButtonsLayout(
            current.copy(
                preset = com.spotineil.core.model.PlayerButtonPreset.Custom,
                bottomRowOrder = order,
            ),
        )
    }
    fun setAudio(audio: com.spotineil.core.model.AudioSettings) = viewModelScope.launch { settings.setAudio(audio) }
    fun setAnimatedArtwork(enabled: Boolean) = viewModelScope.launch { settings.setAnimatedArtwork(enabled) }

    fun setUseSystemColors(enabled: Boolean) = viewModelScope.launch { settings.setUseSystemColors(enabled) }

    fun setVisualizerEnabled(enabled: Boolean) = viewModelScope.launch { settings.setVisualizerEnabled(enabled) }

    fun setLockScreenLyrics(enabled: Boolean) = viewModelScope.launch { settings.setLockScreenLyrics(enabled) }

    /** The Immersive cover switch; off restores the style from before it (Still when there was none). */
    fun setImmersiveCover(enabled: Boolean) = viewModelScope.launch { settings.setImmersiveCover(enabled) }

    fun setShowCoverAtTopOnScroll(enabled: Boolean) = viewModelScope.launch { settings.setShowCoverAtTopOnScroll(enabled) }

    /** Keep a crash report on this phone so it can be read and shared (nothing is sent). */
    fun setCrashLogs(enabled: Boolean) = viewModelScope.launch { settings.setCrashLogsEnabled(enabled) }

    /** A folder picked for downloads ([tree] from the folder picker), or null for Music/Spotineil. */
    fun setDownloadFolder(current: com.spotineil.core.model.DownloadSettings, tree: android.net.Uri?) = viewModelScope.launch {
        val Folder = com.spotineil.core.player.youtube.DownloadFolder
        // (Unless videos are saved in that folder too.)
        current.folderUri?.let { old ->
            if (old != tree?.toString() && old != current.video.folderUri) Folder.releaseAccess(context, android.net.Uri.parse(old))
        }
        if (tree == null) {
            settings.setDownloads(current.copy(folderUri = null, folderName = null))
        } else {
            runCatching { Folder.keepAccess(context, tree) }
            settings.setDownloads(current.copy(folderUri = tree.toString(), folderName = Folder.displayPath(tree)))
        }
    }

    /** A folder picked for music videos, or null for Movies/Spotineil. */
    fun setVideoFolder(current: com.spotineil.core.model.DownloadSettings, tree: android.net.Uri?) = viewModelScope.launch {
        val Folder = com.spotineil.core.player.youtube.DownloadFolder
        current.video.folderUri?.let { old ->
            if (old != tree?.toString() && old != current.folderUri) Folder.releaseAccess(context, android.net.Uri.parse(old))
        }
        val video = if (tree == null) {
            current.video.copy(folderUri = null, folderName = null)
        } else {
            runCatching { Folder.keepAccess(context, tree) }
            current.video.copy(folderUri = tree.toString(), folderName = Folder.displayPath(tree))
        }
        settings.setDownloads(current.copy(video = video))
    }

    fun setDownloads(downloads: com.spotineil.core.model.DownloadSettings) = viewModelScope.launch { settings.setDownloads(downloads) }

    /** Wi-Fi only downloads on/off. */
    fun setDownloadsWifiOnly(enabled: Boolean) = viewModelScope.launch { settings.setDownloadsWifiOnly(enabled) }

    /** Full list of downloads (newest first). */
    val downloads: StateFlow<List<com.spotineil.core.model.DownloadTask>> = downloader.tasks

    /**
     * Total size of finished downloads on the device, grouped by folder. Measured off the main
     * thread and re-measured whenever the download list changes.
     */
    val storageSummary: StateFlow<com.spotineil.core.model.DownloadStorageSummary> = downloader.tasks
        .map { downloader.storageSummary() }
        .flowOn(Dispatchers.IO)
        // A failed size measurement shows the empty summary; it never stops the updates.
        .catch { emit(com.spotineil.core.model.DownloadStorageSummary()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.spotineil.core.model.DownloadStorageSummary())

    /** Takes a download off the list. The saved file stays on the phone. */
    fun removeDownload(id: String) = downloader.remove(id)

    /** Deletes a saved download's file from the phone, then takes it off the list. */
    fun deleteDownloadFile(id: String) = viewModelScope.launch { downloader.deleteSaved(id) }

    /** Clears all finished downloads from the list (files stay). */
    fun clearFinishedDownloads() = downloader.clearFinished()

    /** Deletes the files of every finished download, freeing the space the screen reports. */
    fun deleteFinishedDownloadFiles() = viewModelScope.launch { downloader.deleteFinished() }

    @OptIn(ExperimentalCoilApi::class)
    fun clearCache() = viewModelScope.launch {
        cacheManager.clearAll(includeUserData = false)
        context.imageLoader.memoryCache?.clear()
        context.imageLoader.diskCache?.clear()
        _cacheCleared.tryEmit(Unit)
    }

    val isLoggedIn: StateFlow<Boolean> = auth.isLoggedIn
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), auth.isLoggedInNow())

    fun logout() = viewModelScope.launch {
        player.disconnectSpotify()
        // Back to the free app (no account needed).
        settings.setGuestMode(true)
        auth.logout()
    }
}
