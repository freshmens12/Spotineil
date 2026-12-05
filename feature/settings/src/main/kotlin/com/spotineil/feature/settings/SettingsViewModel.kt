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
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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
) : ViewModel() {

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

    val state: StateFlow<UserSettings> = settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _cacheCleared = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val cacheCleared: SharedFlow<Unit> = _cacheCleared.asSharedFlow()

    fun setTheme(mode: ThemeMode) = viewModelScope.launch { settings.setThemeMode(mode) }
    fun setAccent(accent: AccentColor) = viewModelScope.launch { settings.setAccent(accent) }
    fun setDataSaver(enabled: Boolean) = viewModelScope.launch { settings.setDataSaver(enabled) }
    fun setLanguage(language: AppLanguage) = viewModelScope.launch { settings.setLanguage(language) }
    fun setTransition(mode: TransitionMode) = viewModelScope.launch { settings.setTransition(mode) }
    fun setAudio(audio: com.spotineil.core.model.AudioSettings) = viewModelScope.launch { settings.setAudio(audio) }
    fun setAnimatedArtwork(enabled: Boolean) = viewModelScope.launch { settings.setAnimatedArtwork(enabled) }

    fun setUseSystemColors(enabled: Boolean) = viewModelScope.launch { settings.setUseSystemColors(enabled) }

    fun setVisualizerEnabled(enabled: Boolean) = viewModelScope.launch { settings.setVisualizerEnabled(enabled) }

    fun setLockScreenLyrics(enabled: Boolean) = viewModelScope.launch { settings.setLockScreenLyrics(enabled) }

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
