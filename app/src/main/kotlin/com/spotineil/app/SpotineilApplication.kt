package com.spotineil.app

import android.app.Application
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.spotineil.app.widget.WidgetLink
import com.spotineil.app.widget.WidgetUpdater
import com.spotineil.core.common.SpotifyAppConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltAndroidApp
class SpotineilApplication : Application(), ImageLoaderFactory {

    @Inject lateinit var widgetUpdater: WidgetUpdater
    @Inject lateinit var panelSync: PanelSync
    @Inject lateinit var partySync: PartySync
    @Inject lateinit var youTubeDownloader: com.spotineil.core.player.youtube.YouTubeDownloader
    @Inject lateinit var autoDownloader: com.spotineil.core.player.download.AutoDownloader
    @Inject lateinit var podcastAutoDownloader: com.spotineil.core.player.download.PodcastAutoDownloader
    @Inject lateinit var settings: com.spotineil.core.data.repository.SettingsRepository
    @Inject @com.spotineil.core.common.ApplicationScope
    lateinit var appScope: kotlinx.coroutines.CoroutineScope

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
        // Arm the crash log from the setting as soon as the process starts, not only once the main
        // screen opens. Playback runs in a service: started from a widget, Bluetooth or Android
        // Auto, the app's screen may never open, and a crash there would otherwise go unrecorded.
        appScope.launch {
            settings.settings
                .map { it.crashLogsEnabled }
                .distinctUntilChanged()
                .collect { CrashReporter.setEnabled(this@SpotineilApplication, it) }
        }
        registerShortcuts()
        youTubeDownloader.start()
        autoDownloader.start()
        podcastAutoDownloader.start()
        widgetUpdater.start()
        panelSync.start()
        partySync.start()
    }

    /**
     * Long-press the app icon: Liked Songs, Downloads, Wrapped, Shuffle Liked Songs.
     * Registered dynamically (not in shortcuts.xml) so each intent carries this build's own
     * package — a static intent without a target package arrived as an implicit VIEW and the
     * system showed the app chooser instead of opening Spotineil.
     */
    private fun registerShortcuts() {
        runCatching {
            val manager = getSystemService(ShortcutManager::class.java) ?: return
            fun shortcut(id: String, label: Int, longLabel: Int, icon: Int, destination: String) =
                ShortcutInfo.Builder(this, id)
                    .setShortLabel(getString(label))
                    .setLongLabel(getString(longLabel))
                    .setIcon(Icon.createWithResource(this, icon))
                    .setIntent(
                        Intent(this, MainActivity::class.java).apply {
                            action = Intent.ACTION_VIEW
                            putExtra(WidgetLink.EXTRA_OPEN, destination)
                        },
                    )
                    .build()
            val shortcuts = listOf(
                shortcut("liked", R.string.shortcut_liked, R.string.shortcut_liked_long, R.drawable.ic_widget_liked, WidgetLink.LIKED),
                shortcut("downloads", R.string.shortcut_downloads, R.string.shortcut_downloads_long, R.drawable.ic_shortcut_download, WidgetLink.DOWNLOADS),
                shortcut("wrapped", R.string.shortcut_wrapped, R.string.shortcut_wrapped_long, R.drawable.ic_shortcut_wrapped, WidgetLink.WRAPPED),
                shortcut("shuffle_liked", R.string.shortcut_shuffle, R.string.shortcut_shuffle_long, R.drawable.ic_widget_shuffle, WidgetLink.SHUFFLE_LIKED),
            )
            // Some launchers allow fewer than four: asking for more would throw and lose them all.
            manager.dynamicShortcuts = shortcuts.take(manager.maxShortcutCountPerActivity.coerceAtLeast(1))
        }
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .crossfade(true)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(150L * 1024 * 1024).build() }
        .build()
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun spotifyAppConfig(): SpotifyAppConfig = SpotifyAppConfig(
        clientId = BuildConfig.SPOTIFY_CLIENT_ID,
        redirectUri = BuildConfig.SPOTIFY_REDIRECT_URI,
        scopes = SpotifyAppConfig.SCOPES,
        appVersion = BuildConfig.VERSION_NAME,
    )

    @Provides
    @Singleton
    fun panelConfig(): com.spotineil.core.common.PanelConfig =
        com.spotineil.core.common.PanelConfig(
            baseUrl = BuildConfig.PANEL_URL,
            apiKey = BuildConfig.PANEL_API_KEY,
            appVersion = BuildConfig.VERSION_NAME,
            googleClientId = BuildConfig.GOOGLE_WEB_CLIENT_ID,
        )

    @Provides
    @Singleton
    fun freeSourcesConfig(): com.spotineil.core.common.FreeSourcesConfig =
        com.spotineil.core.common.FreeSourcesConfig(
            jamendoClientId = BuildConfig.JAMENDO_CLIENT_ID,
            lastFmApiKey = BuildConfig.LASTFM_API_KEY,
        )
}
