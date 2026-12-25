package com.spotineil.app

import android.app.Application
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.spotineil.app.widget.WidgetLink
import com.spotineil.app.widget.WidgetUpdater
import com.spotineil.core.common.SpotifyAppConfig
import com.spotineil.core.model.AppLanguage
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
import kotlinx.coroutines.runBlocking

@HiltAndroidApp
class SpotineilApplication : Application(), ImageLoaderFactory, Configuration.Provider {

    @Inject lateinit var widgetUpdater: WidgetUpdater
    @Inject lateinit var panelSync: PanelSync
    @Inject lateinit var partySync: PartySync
    @Inject lateinit var youTubeDownloader: com.spotineil.core.player.youtube.YouTubeDownloader
    @Inject lateinit var autoDownloader: com.spotineil.core.player.download.AutoDownloader
    @Inject lateinit var podcastAutoDownloader: com.spotineil.core.player.download.PodcastAutoDownloader
    @Inject lateinit var settings: com.spotineil.core.data.repository.SettingsRepository
    @Inject lateinit var followedArtists: com.spotineil.core.data.repository.FollowedArtistsRepository
    @Inject @com.spotineil.core.common.ApplicationScope
    lateinit var appScope: kotlinx.coroutines.CoroutineScope

    override fun onCreate() {
        super.onCreate()
        seedNewInstallDefaults()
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
        // Arm (or cancel) the automatic local-file backup whenever its settings change, and on
        // every app start (alarms do not survive a reboot).
        appScope.launch {
            settings.settings
                .map { Triple(it.autoBackupEnabled, it.autoBackupIntervalDays, it.autoBackupLastAt) }
                .distinctUntilChanged()
                .collect { (enabled, intervalDays, lastAt) ->
                    if (enabled) AutoBackups.schedule(this@SpotineilApplication, intervalDays, lastAt)
                    else AutoBackups.cancel(this@SpotineilApplication)
                }
        }
        // Arm (or cancel) the daily new-release check whenever a followed artist is added or removed,
        // and on every app start (alarms do not survive a reboot).
        appScope.launch {
            followedArtists.followed
                .map { it.isNotEmpty() }
                .distinctUntilChanged()
                .collect { any ->
                    if (any) NewReleases.schedule(this@SpotineilApplication)
                    else NewReleases.cancel(this@SpotineilApplication)
                }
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
     * A new install opens in English; a phone that updates keeps the language it had.
     *
     * Runs once, on the first launch after installing, before any screen exists: AppCompat is
     * given the locale up front, so even the first frame is English instead of the phone's
     * language, and the settings DataStore stores the choice so the row (and every later start)
     * agrees. Only ever applied when nothing is stored, so a pick made after this, or one returned
     * by the account backup, is never changed. The marker keeps later launches from running this
     * again — otherwise a person who picked Spanish would see English first on every start.
     */
    private fun seedNewInstallDefaults() {
        val prefs = getSharedPreferences(APP_DEFAULTS_PREFS, MODE_PRIVATE)
        if (!isFreshInstall()) return
        if (!prefs.getBoolean(KEY_LANGUAGE_SEEDED, false)) {
            val wroteLanguage = runCatching {
                runBlocking { settings.setLanguageIfUnset(AppLanguage.English) }
            }.getOrDefault(false)
            if (wroteLanguage) {
                AppCompatDelegate.setApplicationLocales(
                    LocaleListCompat.forLanguageTags(AppLanguage.English.tag),
                )
            }
            prefs.edit().putBoolean(KEY_LANGUAGE_SEEDED, true).apply()
        }
    }

    /**
     * True on the first launch after installing, false once the app has been updated in place.
     * Android records both times at install; any update (sideloaded, from Studio or the store)
     * moves the second one. If the times cannot be read, assume an existing install and leave
     * the language alone — the safer mistake for someone who already had a choice.
     */
    @Suppress("DEPRECATION")
    private fun isFreshInstall(): Boolean = runCatching {
        val info = packageManager.getPackageInfo(packageName, 0)
        info.lastUpdateTime - info.firstInstallTime <= FRESH_INSTALL_WINDOW_MS
    }.getOrDefault(false)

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

    /**
     * WorkManager is used only by the Glance home-screen widgets (their sessions run as work).
     * The default WorkManager initializer is removed from the manifest, so WorkManager starts
     * only when a widget asks for it, not on every app launch (it used to start its job service
     * at launch and could stall the slow emulator).
     */
    override fun getWorkManagerConfiguration(): Configuration = Configuration.Builder().build()

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .crossfade(true)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
        .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(150L * 1024 * 1024).build() }
        .build()
}

/**
 * Install and update times are a few milliseconds apart on a fresh install (two separate
 * system writes) and at least seconds apart on a real update.
 */
private const val FRESH_INSTALL_WINDOW_MS = 5_000L

/** Where the one-time new-install defaults are recorded. */
private const val APP_DEFAULTS_PREFS = "app_defaults"
private const val KEY_LANGUAGE_SEEDED = "language_seeded"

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
            partyWsUrl = BuildConfig.PARTY_WS_URL,
        )

    @Provides
    @Singleton
    fun freeSourcesConfig(): com.spotineil.core.common.FreeSourcesConfig =
        com.spotineil.core.common.FreeSourcesConfig(
            jamendoClientId = BuildConfig.JAMENDO_CLIENT_ID,
            lastFmApiKey = BuildConfig.LASTFM_API_KEY,
        )
}
