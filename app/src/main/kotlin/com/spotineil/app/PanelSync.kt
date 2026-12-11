package com.spotineil.app

import com.spotineil.core.common.ApplicationScope
import com.spotineil.core.data.panel.PanelAccount
import com.spotineil.core.data.panel.PanelPlayback
import com.spotineil.core.data.panel.PanelRepository
import com.spotineil.core.player.PlaybackController
import com.spotineil.core.player.youtube.YouTubeDownloader
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the panel up to date with this phone: what is playing (the live list and the listen
 * history) and the messages the owner sent. It runs in the app scope, so playback started from a
 * widget or the lock screen counts too.
 */
@Singleton
class PanelSync @Inject constructor(
    private val panel: PanelRepository,
    private val player: PlaybackController,
    private val downloader: YouTubeDownloader,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private var wasPlaying = false

    fun start() {
        if (!panel.isConfigured) return
        // The moment a check says banned: stop the music and pause downloads. The lock
        // screen itself comes from the persisted ban state in SpotineilApp; the checks that
        // discovered the ban (register/heartbeat/notifications below) keep running so an
        // unban or an expired temporary ban is picked up and lifts it.
        scope.launch {
            panel.ban.map { it != null }.distinctUntilChanged().collect { banned ->
                if (banned) {
                    runCatching { player.stop() }
                    runCatching { downloader.pauseAllActive() }
                }
            }
        }
        scope.launch {
            runCatching { panel.register() }
            // Signed in: keep the account's library and history up to date with this phone.
            runCatching { panel.syncAccount() }
            runCatching { panel.refreshMessages() }
            while (true) {
                delay(MESSAGE_POLL_MS)
                runCatching { panel.refreshMessages() }
            }
        }
        // Every few minutes, save new likes, playlists and listens to the Google account, so a
        // different phone signed in with the same email finds them.
        scope.launch {
            while (true) {
                delay(ACCOUNT_SAVE_MS)
                runCatching { panel.syncAccount() }
            }
        }
        scope.launch {
            while (true) {
                runCatching { sendHeartbeat() }
                delay(HEARTBEAT_MS)
            }
        }
    }

    /** Where the phone opens the Google sign in (in the browser). */
    suspend fun loginUrl(): String? = runCatching { panel.loginUrl() }.getOrNull()

    /** The browser came back with a one-time code. Then the account's library is loaded or saved. */
    suspend fun completeLogin(code: String): PanelAccount? {
        val account = runCatching { panel.completeLogin(code) }.getOrNull() ?: return null
        runCatching { panel.syncAccount() }
        return account
    }

    private suspend fun sendHeartbeat() {
        val state = player.state.value
        val track = state.track
        if (track == null) {
            if (wasPlaying) {
                panel.heartbeat(PanelPlayback(null, null, null, null, 0, isPlaying = false, source = null))
                wasPlaying = false
            }
            return
        }
        // Only whether something plays and for how long: the panel counts minutes and hours, and
        // never learns which song (the release notes promise this).
        panel.heartbeat(
            PanelPlayback(
                trackId = null,
                title = null,
                artist = null,
                artworkUrl = null,
                positionMs = state.estimatedPosition(System.currentTimeMillis()),
                isPlaying = state.isPlaying,
                source = track.media?.let { if (it.isEpisode) "podcast" else if (it.isLive) "radio" else "local" },
            ),
        )
        wasPlaying = state.isPlaying
    }

    private companion object {
        const val HEARTBEAT_MS = 20_000L
        const val MESSAGE_POLL_MS = 60_000L
        const val ACCOUNT_SAVE_MS = 120_000L
    }
}
