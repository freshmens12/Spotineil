package com.spotineil.feature.discover.free.party

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.data.panel.PartyJoinResult
import com.spotineil.core.data.panel.PartyPublicSeen
import com.spotineil.core.data.panel.PartyRepository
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
    private val player: PlaybackController,
    private val catalog: InnerTubeCatalogRepository,
    private val lyricsRepository: LyricsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    val room = party.room
    val live = party.live
    val hosted = party.hosted
    val playback = player.state

    init {
        // The room ended on the panel (host ended it elsewhere, or the empty-room sweep):
        // say so once; the room flow going null takes the screen back to setup.
        viewModelScope.launch {
            party.ended.collect { notify(R.string.party_ended) }
        }
    }

    private val _message = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val message: SharedFlow<String> = _message.asSharedFlow()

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

    /** The party screen is on screen again: this phone plays the party's song once more. */
    fun onPartyScreenVisible() {
        party.requestPartyAudioAdopt()
        party.requestSync()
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
                PartyJoinResult.Failed -> notify(R.string.party_connection)
            }
        } finally {
            _busy.value = false
        }
    }

    /** Leaves the room; it keeps playing for everyone else. */
    fun leave() = party.leave()

    /** Host only: ends the room and deletes its chat and requests. */
    fun end() = viewModelScope.launch {
        if (!party.end()) notify(R.string.party_connection)
    }

    fun setApproval(value: Boolean) = viewModelScope.launch {
        if (!party.updateSettings(requireApproval = value)) notify(R.string.party_panel_update)
    }

    fun setTheme(key: String) = viewModelScope.launch {
        if (!party.updateSettings(theme = key)) notify(R.string.party_panel_update)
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
        if (!party.sendMessage(text)) notify(R.string.party_panel_update)
    }

    /** A guest asks for a song. With approval off the panel adds it straight away. */
    fun request(video: YouTubeVideo) = viewModelScope.launch {
        val ok = party.requestTrack(video.toPlayable())
        notify(if (ok) R.string.party_request_sent else R.string.party_panel_update)
        if (ok) clearSearch()
    }

    /** Host only: puts the song right after the one playing, in the room straight away. */
    fun playNext(video: YouTubeVideo) {
        player.playNext(listOf(video.toPlayable()))
        party.requestSync()
        notify(R.string.party_added)
        clearSearch()
    }

    /** Host only: adds the song at the end of the party queue, in the room straight away. */
    fun addToEnd(video: YouTubeVideo) {
        player.addToQueueEnd(listOf(video.toPlayable()))
        party.requestSync()
        notify(R.string.party_added)
        clearSearch()
    }

    fun decide(id: String, approve: Boolean) = viewModelScope.launch {
        if (!party.decideRequest(id, approve)) notify(R.string.party_panel_update)
    }

    /** Host only: jumps to a song already in the room's queue. */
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
