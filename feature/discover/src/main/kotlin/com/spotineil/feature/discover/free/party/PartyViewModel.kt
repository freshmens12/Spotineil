package com.spotineil.feature.discover.free.party

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.data.panel.PanelRepository
import com.spotineil.core.data.panel.PanelSignIn
import com.spotineil.core.data.panel.PartyJoinResult
import com.spotineil.core.data.panel.PartyMessage
import com.spotineil.core.data.panel.PartyPublicSeen
import com.spotineil.core.data.panel.PartyRepository
import com.spotineil.core.data.panel.SignInResult
import com.spotineil.core.data.repository.LyricsQuery
import com.spotineil.core.data.repository.LyricsRepository
import com.spotineil.core.model.Lyrics
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.YouTubeVideo
import com.spotineil.core.model.toPlayable
import com.spotineil.core.model.youtubeVideoId
import com.spotineil.core.player.PlaybackController
import com.spotineil.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Lyrics for the party's current song, as the party screen shows them. */
sealed interface PartyLyricsUi {
    data object Idle : PartyLyricsUi
    data object Loading : PartyLyricsUi
    data object NotAvailable : PartyLyricsUi
    data class Loaded(val mediaId: String, val lyrics: Lyrics) : PartyLyricsUi
}

/**
 * The Listen Party screen's state and actions. The room itself is kept by [PartyRepository];
 * this reads it and turns taps into panel calls and player commands. Song search uses the
 * InnerTube catalog (no API key), so a guest can look for a song without leaving the screen.
 */
@HiltViewModel
class PartyViewModel @Inject constructor(
    private val party: PartyRepository,
    private val panel: PanelRepository,
    private val google: PanelSignIn,
    private val player: PlaybackController,
    private val catalog: InnerTubeCatalogRepository,
    private val lyricsRepository: LyricsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val room = party.room
    val live = party.live
    val hosted = party.hosted
    val playback = player.state

    /** The recap of the party that just ended (null until one is fetched). */
    val recap = party.recap

    /** The signed-in Google account. Listen Party needs one; null means show the sign-in card. */
    val account = panel.account

    /** Whether the panel can sign anyone in at all (the sign-in button is useless without it). */
    val panelConfigured: Boolean get() = panel.isConfigured

    /** A Google sign-in is on its way; the setup sign-in button waits for it. */
    private val _signInBusy = MutableStateFlow(false)
    val signInBusy: StateFlow<Boolean> = _signInBusy.asStateFlow()

    /**
     * The name this phone shows in the party. Defaults to the Google account's name (then the
     * email's first part); a name typed here is saved on this phone and sent with every join.
     */
    private val _displayName = MutableStateFlow(party.memberName())
    val displayName: StateFlow<String> = _displayName.asStateFlow()

    init {
        // The room ended on the panel (host ended it elsewhere, or the empty-room sweep):
        // say so once; the room flow going null takes the screen back to setup.
        viewModelScope.launch {
            party.ended.collect { notify(R.string.party_ended) }
        }
        // Signing in (or out) changes the default party name.
        viewModelScope.launch {
            panel.account.collect { _displayName.value = party.memberName() }
        }
    }

    /** Re-reads the party name (after a rename in another place, or a finished sign-in). */
    fun refreshDisplayName() {
        _displayName.value = party.memberName()
    }

    /** Saves this phone's party name and tells the room, when in one. Blank uses the Google name. */
    fun saveDisplayName(name: String) = viewModelScope.launch {
        party.rename(name)
        _displayName.value = party.memberName()
        notify(R.string.party_name_saved)
    }

    private var signInWatchJob: Job? = null

    /**
     * Watches the saved account after Google's page opens in the browser: the sign-in finishes
     * there, so the account (and the party screen) updates a moment later without a tap.
     */
    private fun watchSavedAccount() {
        signInWatchJob?.cancel()
        signInWatchJob = viewModelScope.launch {
            repeat(60) {
                delay(1_000)
                panel.refreshAccount()
                if (panel.account.value != null) return@launch
            }
        }
    }

    /** Signs in with Google from the party setup screen (same flow as Settings → Account). */
    fun signIn(context: Context) {
        if (_signInBusy.value) return
        viewModelScope.launch {
            _signInBusy.value = true
            try {
                when (google.signIn(context)) {
                    is SignInResult.Done -> refreshDisplayName()
                    SignInResult.BrowserOpened -> watchSavedAccount()
                    SignInResult.Cancelled -> Unit
                    SignInResult.Failed -> notify(R.string.party_sign_in_failed)
                    SignInResult.NotAvailable -> notify(
                        if (panel.isConfigured) R.string.party_sign_in_failed
                        else R.string.party_sign_in_unavailable,
                    )
                }
            } finally {
                _signInBusy.value = false
            }
        }
    }

    private val _message = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val message: SharedFlow<String> = _message.asSharedFlow()

    /** The chat message this phone is replying to, shown above the input; null when not replying. */
    private val _replyTo = MutableStateFlow<PartyMessage?>(null)
    val replyTo: StateFlow<PartyMessage?> = _replyTo.asStateFlow()

    /** Starts (or cancels) a reply to [message]. */
    fun setReply(message: PartyMessage?) {
        _replyTo.value = message
    }

    /** Hides the recap screen. */
    fun dismissRecap() = party.clearRecap()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _results = MutableStateFlow<List<YouTubeVideo>>(emptyList())
    val results: StateFlow<List<YouTubeVideo>> = _results.asStateFlow()

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    /** A create/join call is on its way; the setup buttons wait for it. */
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    /**
     * Public parties for the setup screen. Null while unknown or when the panel has no
     * public route yet, so the section stays hidden instead of looking broken.
     */
    private val _publicRooms = MutableStateFlow<List<PartyPublicSeen>?>(null)
    val publicRooms: StateFlow<List<PartyPublicSeen>?> = _publicRooms.asStateFlow()

    private var publicJob: Job? = null

    /** Refreshes the public list every few seconds while the setup screen is visible. */
    fun startPublicRefresh() {
        publicJob?.cancel()
        publicJob = viewModelScope.launch {
            while (true) {
                party.publicRooms()?.let { _publicRooms.value = it }
                delay(PUBLIC_REFRESH_MS)
            }
        }
    }

    fun stopPublicRefresh() {
        publicJob?.cancel()
        publicJob = null
    }

    fun refreshPublic() = viewModelScope.launch {
        party.publicRooms()?.let { _publicRooms.value = it }
    }

    /** Lyrics for the room's current song; loaded once per song by the Now Playing card. */
    private val _lyricsUi = MutableStateFlow<PartyLyricsUi>(PartyLyricsUi.Idle)
    val lyricsUi: StateFlow<PartyLyricsUi> = _lyricsUi.asStateFlow()

    private var lyricsJob: Job? = null
    private var lyricsForId: String? = null

    fun loadLyrics(media: PlayableMedia) {
        if (lyricsForId == media.mediaId) return
        lyricsForId = media.mediaId
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            _lyricsUi.value = PartyLyricsUi.Loading
            val lyrics = if (media.isEpisode) {
                null
            } else {
                runCatching {
                    lyricsRepository.lyrics(
                        LyricsQuery(
                            trackName = media.title,
                            artistName = media.artist,
                            albumName = media.album,
                            durationMs = media.durationMs,
                            videoId = media.youtubeVideoId,
                        ),
                    )
                }.getOrNull()
            }
            _lyricsUi.value = if (lyrics == null || lyrics.isInstrumental) {
                PartyLyricsUi.NotAvailable
            } else {
                PartyLyricsUi.Loaded(media.mediaId, lyrics)
            }
        }
    }

    private var wakeRequested = false

    /** The setup screen opened: wake the party service once, before anyone creates or joins. */
    fun onSetupScreenVisible() = wakeOnce()

    /**
     * The party room is on screen again: this phone plays the party's song once more, and
     * the party service is woken once per visit — a sleeping Render service takes about a
     * minute to start, so it should begin before anyone creates or joins.
     */
    fun onPartyScreenVisible() {
        refreshDisplayName()
        party.requestPartyAudioAdopt()
        party.requestSync()
        wakeOnce()
    }

    private fun wakeOnce() {
        if (wakeRequested) return
        wakeRequested = true
        party.wakeUp()
    }

    private var searchJob: Job? = null

    /** Looks for a song as the text changes, shortly after the last key. */
    fun onQueryChange(text: String) {
        _query.value = text
        searchJob?.cancel()
        val query = text.trim()
        if (query.length < 2) {
            _results.value = emptyList()
            _searching.value = false
            return
        }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DELAY_MS)
            _searching.value = true
            _results.value = catalog.searchSongs(query).getOrDefault(emptyList()).take(SEARCH_LIMIT)
            _searching.value = false
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _query.value = ""
        _results.value = emptyList()
        _searching.value = false
    }

    /** Starts a party from the queue that is on this phone right now. */
    fun createParty(name: String, isPublic: Boolean) = viewModelScope.launch {
        if (!_busy.compareAndSet(expect = false, update = true)) return@launch
        try {
            if (panel.account.value == null) {
                notify(R.string.party_sign_in_title)
                return@launch
            }
            val queue = runCatching { player.queue() }.getOrNull()
            val media = (listOfNotNull(queue?.current) + queue?.upcoming.orEmpty())
                .mapNotNull { it.media }
                // Only songs every phone can fetch can be in a party; a local file only exists here.
                .filter { it.uri.startsWith("ytmusic:") || it.uri.startsWith("http") }
            if (media.isEmpty()) {
                notify(R.string.party_nothing_playing)
                return@launch
            }
            val state = player.state.value
            val cleanName = name.trim().ifBlank { context.getString(R.string.party_default_name) }
            val ok = party.create(
                cleanName,
                media,
                state.isPlaying,
                state.estimatedPosition(System.currentTimeMillis()),
                isPublic,
            )
            if (!ok) notify(R.string.party_connection)
        } finally {
            _busy.value = false
        }
    }

    fun join(code: String) = viewModelScope.launch {
        if (!_busy.compareAndSet(expect = false, update = true)) return@launch
        try {
            when (party.join(code)) {
                PartyJoinResult.Ok -> Unit
                PartyJoinResult.Full -> notify(R.string.party_full)
                PartyJoinResult.NeedsSignIn -> notify(R.string.party_sign_in_title)
                PartyJoinResult.NotFound, PartyJoinResult.Failed -> notify(R.string.party_not_found)
            }
        } finally {
            _busy.value = false
        }
    }

    /**
     * Comes back as the host of the party this phone created earlier — no code to type,
     * because the panel already knows this phone as the room's host. If the room is gone
     * (ended, or swept after a minute empty), the shortcut is dropped.
     */
    fun rejoinHosted() = viewModelScope.launch {
        if (!_busy.compareAndSet(expect = false, update = true)) return@launch
        try {
            val hosted = party.hosted.value ?: return@launch
            when (party.join(hosted.code)) {
                PartyJoinResult.Ok -> Unit
                PartyJoinResult.NotFound -> {
                    party.forgetHosted()
                    notify(R.string.party_ended)
                }
                PartyJoinResult.Full -> notify(R.string.party_full)
                PartyJoinResult.NeedsSignIn -> notify(R.string.party_sign_in_title)
                PartyJoinResult.Failed -> notify(R.string.party_connection)
            }
        } finally {
            _busy.value = false
        }
    }

    /** Leaves the room; it keeps playing for everyone else. */
    fun leave() {
        _replyTo.value = null
        party.leave()
    }

    /** Host only: ends the room and deletes its chat and requests. */
    fun end() {
        _replyTo.value = null
        viewModelScope.launch {
            if (!party.end()) notify(R.string.party_connection)
        }
    }

    fun setApproval(value: Boolean) = viewModelScope.launch {
        if (!party.updateSettings(requireApproval = value)) notify(R.string.party_panel_update)
    }

    fun setTheme(key: String) = viewModelScope.launch {
        if (!party.updateSettings(theme = key)) notify(R.string.party_panel_update)
    }

    /** Host only: shows the current song's music video on every phone in the room, or the cover. */
    fun setVideo(value: Boolean) = viewModelScope.launch {
        if (party.live.value?.video == value) return@launch
        if (!party.updateSettings(video = value)) notify(R.string.party_panel_update)
    }

    /** Host only: renames the party. */
    fun setName(name: String) = viewModelScope.launch {
        val clean = name.trim()
        if (clean.isNotEmpty() && !party.updateSettings(name = clean)) notify(R.string.party_panel_update)
    }

    /** Host only: makes the party findable by anyone, or code-only again. */
    fun setVisibility(isPublic: Boolean) = viewModelScope.launch {
        if (!party.updateSettings(isPublic = isPublic)) notify(R.string.party_panel_update)
    }

    fun send(text: String) = viewModelScope.launch {
        if (text.isBlank()) return@launch
        val replyTo = _replyTo.value?.id
        if (party.sendMessage(text, replyTo)) {
            if (_replyTo.value?.id == replyTo) _replyTo.value = null
        } else {
            notify(R.string.party_panel_update)
        }
    }

    /** "Want this next": votes for an upcoming song (or takes the vote back). */
    fun toggleVote(mediaId: String) = viewModelScope.launch {
        if (!party.toggleVote(mediaId)) notify(R.string.party_panel_update)
    }

    /** A guest asks for a song. With approval off the panel adds it straight away. */
    fun request(video: YouTubeVideo) = viewModelScope.launch {
        val ok = party.requestTrack(video.toPlayable())
        notify(if (ok) R.string.party_request_sent else R.string.party_panel_update)
        if (ok) clearSearch()
    }

    /** A guest asks the host for a party look. The host approves it in Requests. */
    fun requestTheme(themeKey: String) = viewModelScope.launch {
        val ok = party.requestTheme(themeKey)
        notify(if (ok) R.string.party_theme_request_sent else R.string.party_panel_update)
    }

    /** Host only: puts the song right after the one playing, in the room straight away. */
    fun playNext(video: YouTubeVideo) {
        player.playNext(listOf(video.toPlayable()))
        party.requestSync()
        notify(R.string.party_added)
        clearSearch()
    }

    /**
     * Adds the song at the end of the party queue, in the room straight away. The host's own
     * queue is the room's list; a guest with open control (approval off) appends to the room
     * list on the panel instead, and every phone picks it up on the next round.
     */
    fun addToEnd(video: YouTubeVideo) {
        val media = video.toPlayable()
        if (party.live.value?.youAreHost == true) {
            player.addToQueueEnd(listOf(media))
            party.requestSync()
            notify(R.string.party_added)
            clearSearch()
        } else {
            viewModelScope.launch {
                val ok = party.appendTrack(media)
                if (ok) {
                    party.requestSync()
                    notify(R.string.party_added)
                    clearSearch()
                } else {
                    notify(R.string.party_panel_update)
                }
            }
        }
    }

    fun decide(id: String, approve: Boolean) = viewModelScope.launch {
        if (!party.decideRequest(id, approve)) notify(R.string.party_panel_update)
    }

    /** Jumps the room to a song already in its queue (the host, or a guest with open control). */
    fun playNow(index: Int) {
        val seen = party.live.value ?: return
        if (seen.tracks.isEmpty()) return
        player.playMedia(seen.tracks, index.coerceIn(0, seen.tracks.lastIndex))
        party.requestSync()
    }

    // Transport taps report to the room at once, so guests follow within a round-trip
    // instead of up to one poll later.
    fun togglePlay() {
        player.togglePlayPause()
        party.requestSync()
    }

    fun next() {
        player.next()
        party.requestSync()
    }

    fun previous() {
        player.previous()
        party.requestSync()
    }

    fun seek(positionMs: Long) {
        player.seekTo(positionMs)
        party.requestSync()
    }

    fun copyCode(code: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText("party_code", code))
        Toast.makeText(context, R.string.party_copied, Toast.LENGTH_SHORT).show()
    }

    private fun notify(@StringRes text: Int) {
        _message.tryEmit(context.getString(text))
    }

    private companion object {
        const val SEARCH_DELAY_MS = 450L
        const val SEARCH_LIMIT = 20
        const val PUBLIC_REFRESH_MS = 5_000L
    }
}
