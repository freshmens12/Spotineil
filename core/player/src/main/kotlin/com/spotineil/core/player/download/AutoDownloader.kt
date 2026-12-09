package com.spotineil.core.player.download

import com.spotineil.core.common.ApplicationScope
import com.spotineil.core.data.repository.AutoDownloadRepository
import com.spotineil.core.data.repository.LikedMediaRepository
import com.spotineil.core.data.repository.UserPlaylistRepository
import com.spotineil.core.model.AutoDownloadRule
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.player.youtube.YouTubeDownloader
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the playlists marked "keep downloaded" downloaded. Watches each one and saves anything
 * added to it, in the file type picked in Settings → Downloads unless the rule says otherwise.
 *
 * Songs already saved, already on their way, or that cannot be downloaded at all are left alone,
 * so nothing is fetched twice. Wi-Fi-only and the free-space check are the downloader's own job,
 * so the same rules apply as when you tap download yourself.
 */
@Singleton
class AutoDownloader @Inject constructor(
    private val rules: AutoDownloadRepository,
    private val liked: LikedMediaRepository,
    private val playlists: UserPlaylistRepository,
    private val downloader: YouTubeDownloader,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private var started = false

    /** Called once when the app starts. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            rules.rules
                .map { list -> list.filter { it.enabled } }
                .distinctUntilChanged()
                .flatMapLatest { enabled ->
                    if (enabled.isEmpty()) flowOf(emptyList()) else {
                        combine(enabled.map { rule -> songsOf(rule).map { rule to it } }) { it.toList() }
                    }
                }
                .collect { pairs -> pairs.forEach { (rule, songs) -> sync(rule, songs) } }
        }
    }

    private fun songsOf(rule: AutoDownloadRule): Flow<List<PlayableMedia>> =
        if (rule.isLikedSongs) liked.liked else playlists.songs(rule.id)

    private suspend fun sync(rule: AutoDownloadRule, songs: List<PlayableMedia>) {
        if (songs.isEmpty()) return
        val missing = downloader.notYetSaved(songs)
        if (missing.isEmpty()) return
        downloader.downloadCollection(rule.name, missing, rule.format)
        rules.markSynced(rule.id)
    }
}
