package com.spotineil.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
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
    @Inject lateinit var youTubeDownloader: com.spotineil.core.player.youtube.YouTubeDownloader
    @Inject lateinit var autoDownloader: com.spotineil.core.player.download.AutoDownloader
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
        youTubeDownloader.start()
        autoDownloader.start()
        widgetUpdater.start()
        panelSync.start()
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
