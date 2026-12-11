package com.spotineil.core.player.download

import com.spotineil.core.common.ApplicationScope
import com.spotineil.core.common.BanGate
import com.spotineil.core.data.repository.PodcastPlaybackRepository
import com.spotineil.core.data.repository.PodcastRepository
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.player.youtube.YouTubeDownloader
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Saves new podcast episodes by themselves (Settings → Downloads → automatic podcast
 * downloads, off until turned on). Each pass checks the followed shows' feeds and saves the
 * newest finished-not-yet episodes from the last week — never a whole back catalogue. The
 * downloader's own Wi-Fi-only and free-space rules apply, exactly as for a manual download.
 */
@Singleton
class PodcastAutoDownloader @Inject constructor(
    private val podcasts: PodcastRepository,
    private val playback: PodcastPlaybackRepository,
    private val settings: SettingsRepository,
    private val downloader: YouTubeDownloader,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private var started = false

    /** Called once when the app starts. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            settings.settings
                .map { it.downloads.autoDownloadPodcasts }
                .distinctUntilChanged()
                .flatMapLatest { enabled ->
                    if (!enabled) {
                        flowOf(Unit)
                    } else {
                        flow {
                            while (true) {
                                runCatching { syncAll() }
                                emit(Unit)
                                delay(SYNC_MS)
                            }
                        }
                    }
                }
                .collect { }
        }
    }

    private suspend fun syncAll() {
        if (BanGate.banned.value) return
        val shows = runCatching { podcasts.followed.first() }.getOrDefault(emptyList())
        val since = System.currentTimeMillis() - RECENT_MS
        for (show in shows) {
            val detail = runCatching { podcasts.detail(show) }.getOrNull() ?: continue
            val progress = runCatching { playback.progress(show.feedUrl).first() }.getOrDefault(emptyMap())
            detail.episodes
                .filter { ep ->
                    // An episode whose feed date would not parse counts as fresh here: the
                    // newest-few cap below keeps this from becoming a back-catalogue grab.
                    val published = ep.publishedAtMs
                    (published == null || published >= since) && progress[ep.id]?.isFinished != true
                }
                .sortedByDescending { it.publishedAtMs ?: 0L }
                .take(MAX_PER_SHOW)
                .forEach { episode -> downloader.downloadEpisode(show, episode) }
        }
    }

    private companion object {
        const val SYNC_MS = 6L * 60L * 60L * 1000L
        const val RECENT_MS = 7L * 24L * 60L * 60L * 1000L
        const val MAX_PER_SHOW = 3
    }
}
