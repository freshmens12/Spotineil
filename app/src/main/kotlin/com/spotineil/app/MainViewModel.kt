package com.spotineil.app

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.data.panel.PanelRepository
import com.spotineil.core.data.panel.PanelSignIn
import com.spotineil.core.data.panel.SignInResult
import com.spotineil.core.data.repository.AuthRepository
import com.spotineil.core.data.repository.LikedMediaRepository
import com.spotineil.core.data.repository.ListeningTimeRepository
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.model.SupportPromptState
import com.spotineil.core.model.YouTubeVideo
import com.spotineil.app.widget.WidgetLink
import com.spotineil.core.model.UserSettings
import com.spotineil.core.model.YOUTUBE_MEDIA_PREFIX
import com.spotineil.feature.discover.free.FreePlayer
import com.spotineil.core.player.PlaybackController
import com.spotineil.core.player.PlayerEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface MainUiState {
    data object Loading : MainUiState
    data class Ready(val settings: UserSettings, val isLoggedIn: Boolean) : MainUiState
}

@HiltViewModel
class MainViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val auth: AuthRepository,
    private val player: PlaybackController,
    private val freePlayer: FreePlayer,
    private val panelSignIn: PanelSignIn,
    private val catalog: InnerTubeCatalogRepository,
    private val liked: LikedMediaRepository,
    private val panel: PanelRepository,
    private val listeningTime: ListeningTimeRepository,
) : ViewModel() {

    /** The panel ban, if any: the root lock screen shows while this is non-null. */
    val ban = panel.ban
    val deviceId: String get() = panel.deviceId

    /** The signed-in Google email, for the ban lock screen's support link. */
    val accountEmail: StateFlow<String?> = panel.account
        .map { it?.email }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val canSignInWithGoogle: Boolean get() = panelSignIn.isConfigured

    private val _googleSigningIn = MutableStateFlow(false)
    val googleSigningIn: StateFlow<Boolean> = _googleSigningIn.asStateFlow()

    val uiState: StateFlow<MainUiState> = combine(settings.settings, auth.isLoggedIn) { s, loggedIn ->
        MainUiState.Ready(s, loggedIn)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, MainUiState.Loading)

    val hasTrack: StateFlow<Boolean> = player.state.map { it.track != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val playerEvents: SharedFlow<PlayerEvent> = player.events

    /** Accumulated listening time and the Support the Developer popup state. */
    val supportPrompt: StateFlow<SupportPromptState> = listeningTime.state

    fun markSupportPromptShown() = listeningTime.markPromptShown()

    fun dismissSupportPrompt() = listeningTime.dismissPrompt()

    fun markSupportOpened() = listeningTime.markSupportOpened()

    fun isLoggedInNow(): Boolean = auth.isLoggedInNow()

    /** Welcome screen's "Get started": open the app (remembered, so Welcome shows only once). */
    fun finishWelcome() = viewModelScope.launch { settings.setGuestMode(true) }

    /** Optional Google sign-in on the Welcome screen. */
    fun signInWithGoogle(context: Context, onMessage: (String) -> Unit) {
        if (_googleSigningIn.value) return
        viewModelScope.launch {
            _googleSigningIn.value = true
            try {
                when (val result = panelSignIn.signIn(context)) {
                    is SignInResult.Done -> {
                        onMessage(context.getString(R.string.panel_sign_in_done, result.account.email))
                        settings.setGuestMode(true)
                    }
                    SignInResult.BrowserOpened, SignInResult.Cancelled -> Unit
                    SignInResult.Failed, SignInResult.NotAvailable ->
                        onMessage(context.getString(R.string.panel_sign_in_failed))
                }
            } finally {
                _googleSigningIn.value = false
            }
        }
    }

    /** Screens a home-screen widget asked for; the navigation collects them. */
    private val _open = Channel<String>(Channel.BUFFERED)
    val openRequests = _open.receiveAsFlow()

    /** A widget opened the app on [destination] (one of [WidgetLink]). */
    fun openFromWidget(destination: String) {
        viewModelScope.launch {
            when (destination) {
                WidgetLink.RESUME -> {
                    // Nothing playing: bring back the last session, then show it.
                    val session = if (player.state.value.track == null) freePlayer.youTubeSession.first() else null
                    if (session != null) {
                        freePlayer.continueYouTube(session)
                        _open.send(WidgetLink.PLAYER)
                    } else if (player.state.value.track != null) {
                        _open.send(if (isPlayingYouTube()) WidgetLink.PLAYER else WidgetLink.EXPAND)
                    }
                }
                WidgetLink.PLAYER -> _open.send(if (isPlayingYouTube()) WidgetLink.PLAYER else WidgetLink.EXPAND)
                WidgetLink.PARTY_MODE -> {
                    // The free app collects openRequests; the logged-in shell just stays on the app.
                    if (panel.isBanned() || auth.isLoggedInNow()) return@launch
                    if (hasTrack.value) com.spotineil.core.player.local.PartyGate.requestStart()
                    _open.send(WidgetLink.EXPAND)
                }
                WidgetLink.SHUFFLE_LIKED -> {
                    if (panel.isBanned()) return@launch
                    val songs = liked.liked.first()
                    if (songs.isEmpty()) {
                        _open.send(WidgetLink.LIKED)
                    } else {
                        freePlayer.playMedia(songs.shuffled(), 0)
                        _open.send(WidgetLink.EXPAND)
                    }
                }
                else -> _open.send(destination)
            }
        }
    }

    /**
     * A YouTube link the app was opened with: play it audio-only here, then show the player.
     * A playlist starts at the linked video when the link carries one. [onDone] reports whether
     * anything could be played, so the caller can tell the person plainly when it could not.
     */
    fun openYouTubeLink(link: YouTubeLink, onDone: (Boolean) -> Unit) {
        if (panel.isBanned()) {
            onDone(false)
            return
        }
        viewModelScope.launch {
            val ok = runCatching {
                // A playlist that cannot be read (YouTube "Mix" lists, "RD…", or private ones) falls
                // back to the video in the same link instead of failing.
                val songs = link.browseId?.let { catalog.collectionSongs(it).getOrNull() }.orEmpty()
                when {
                    songs.isNotEmpty() -> {
                        val start = songs.indexOfFirst { it.id == link.videoId }.takeIf { it >= 0 } ?: 0
                        freePlayer.playYouTube(songs, start)
                        true
                    }
                    link.videoId != null -> {
                        val video = catalog.videoById(link.videoId).getOrNull() ?: YouTubeVideo(
                            id = link.videoId,
                            title = "",
                            channel = "",
                            thumbnailUrl = "https://i.ytimg.com/vi/${link.videoId}/hqdefault.jpg",
                            durationMs = 0L,
                        )
                        freePlayer.playYouTube(listOf(video), 0)
                        true
                    }
                    link.channelId != null -> {
                        _open.send("artist:${link.channelId}")
                        true
                    }
                    else -> false
                }
            }.getOrDefault(false)
            if (ok && link.channelId == null) _open.send(WidgetLink.PLAYER)
            onDone(ok)
        }
    }

    private fun isPlayingYouTube() = player.state.value.track?.uri?.startsWith(YOUTUBE_MEDIA_PREFIX) == true
}

@Composable
fun StateFlow<MainUiState>.collectAsStateValue(): MainUiState {
    val value by collectAsStateWithLifecycle()
    return value
}
