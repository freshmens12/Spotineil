package com.spotineil.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.repository.FloatingWidgetsState
import com.spotineil.core.data.repository.LibraryRepository
import com.spotineil.core.data.repository.LikedMediaRepository
import com.spotineil.core.data.repository.LyricsQuery
import com.spotineil.core.data.repository.LyricsRepository
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.data.repository.UserRepository
import com.spotineil.core.model.FloatRect
import com.spotineil.core.model.Lyrics
import com.spotineil.core.model.MiniPlayerDisplay
import com.spotineil.core.model.resolveFloatingOverlap
import com.spotineil.core.model.NowPlayingTrack
import com.spotineil.core.model.PlaybackQueue
import com.spotineil.core.model.PlaybackSource
import com.spotineil.core.model.PlaybackState
import com.spotineil.core.model.Product
import com.spotineil.core.model.RemoteConnectionState
import com.spotineil.core.model.toPlayable
import com.spotineil.core.model.youtubeVideoId
import com.spotineil.core.player.PlaybackController
import com.spotineil.core.player.SleepTimerOption
import com.spotineil.core.player.SleepTimerState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlayerUiState(
    val playback: PlaybackState = PlaybackState(),
    val positionMs: Long = 0,
    val isLiked: Boolean? = null,
    val showFreeNotice: Boolean = false,
    val connection: RemoteConnectionState = RemoteConnectionState.Disconnected,
    val sleepTimer: SleepTimerState = SleepTimerState(),
) {
    val track: NowPlayingTrack? get() = playback.track
    val hasTrack: Boolean get() = playback.track != null
    val progress: Float
        get() = track?.durationMs?.takeIf { it > 0 }?.let { (positionMs.toFloat() / it).coerceIn(0f, 1f) } ?: 0f
    /** Spotify tracks are liked on Spotify; free/local songs go to the on-device "Liked songs" (not radio). */
    val canLike: Boolean
        get() = (playback.source != PlaybackSource.Local && track?.spotifyId != null) ||
            (playback.source == PlaybackSource.Local && track?.media != null && track?.isLive == false)
}

/** Ticks the interpolated position so the seek bar moves smoothly between player updates. */
internal fun positionFlow(state: PlaybackState, tickMs: Long = 250, now: () -> Long = System::currentTimeMillis): Flow<Long> =
    if (!state.isPlaying) flowOf(state.positionMs)
    else flow {
        while (true) {
            emit(state.estimatedPosition(now()))
            delay(tickMs)
        }
    }

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val player: PlaybackController,
    private val library: LibraryRepository,
    private val likedMedia: LikedMediaRepository,
    users: UserRepository,
    private val userPlaylists: javax.inject.Provider<com.spotineil.core.data.repository.UserPlaylistRepository>,
    private val voice: com.spotineil.core.player.VoiceCommandRunner,
    private val settingsRepo: SettingsRepository,
    private val widgets: FloatingWidgetsState,
    // Nullable so the plain unit tests can construct this VM without a DataStore; Hilt always provides it.
    private val skipSegments: com.spotineil.core.data.repository.SkipSegmentsRepository? = null,
) : ViewModel() {

    /** This song's saved intro/outro skip setting, if any (see SkipSegmentsRepository). */
    val savedSkipSegment: StateFlow<com.spotineil.core.model.SkipSegment?> =
        if (skipSegments == null) {
            MutableStateFlow(null)
        } else {
            combine(
                player.state.map { it.track?.uri }.distinctUntilChanged(),
                skipSegments.segments,
            ) { uri, segments -> uri?.let { segments[it] } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
        }

    /** Saves (or with null, clears) the current song's intro/outro skip setting. */
    fun saveSkipSegment(segment: com.spotineil.core.model.SkipSegment?) {
        val repo = skipSegments ?: return
        val track = player.state.value.track ?: return
        viewModelScope.launch {
            if (segment == null) {
                repo.clear(track.uri)
            } else {
                repo.set(track.uri, segment.copy(title = track.name, artist = track.artists))
            }
        }
    }

    /** Where the mini player is shown: docked at the bottom, or a draggable floating widget. */
    val miniPlayerDisplay: StateFlow<MiniPlayerDisplay> = settingsRepo.settings
        .map { it.miniPlayerDisplay }
        .stateIn(viewModelScope, SharingStarted.Eagerly, MiniPlayerDisplay.Bottom)

    /** Where the floating mini player was left (fractions of its moving range), if anywhere. */
    val floatingFraction: StateFlow<Pair<Float, Float>?> = settingsRepo.settings
        .map { s -> s.floatingPlayerX?.let { x -> s.floatingPlayerY?.let { y -> x to y } } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The Home microphone's rect, so a dropped floating player can move aside for it. */
    val micRect: StateFlow<FloatRect?> = widgets.micRect

    /**
     * A floating-player drop just ended at [rect] inside a container the widget can move
     * across by ([maxX], [maxY]) pixels: settle it clear of the microphone, remember the
     * spot, report the rect for the mic's sake, and hand the resting rect back.
     */
    fun settleFloatingDrop(rect: FloatRect, maxX: Float, maxY: Float): FloatRect {
        val resolved = resolveFloatingOverlap(
            moved = rect,
            fixed = widgets.micRect.value,
            boundsWidth = maxX + rect.width,
            boundsHeight = maxY + rect.height,
        )
        widgets.reportPlayer(resolved)
        viewModelScope.launch {
            settingsRepo.setFloatingPlayerPosition(
                if (maxX > 0f) resolved.left / maxX else null,
                if (maxY > 0f) resolved.top / maxY else null,
            )
        }
        return resolved
    }

    /** Reports the floating player's rect as shown (expanded or collapsed), without moving it. */
    fun reportFloatingRect(rect: FloatRect) = widgets.reportPlayer(rect)

    /** The floating player left the screen (docked mode, or the full player is open). */
    fun clearFloatingRect() = widgets.clearPlayer()

    private val liked = MutableStateFlow<Boolean?>(null)

    val uiState: StateFlow<PlayerUiState> = combine(
        player.state,
        player.state.flatMapLatest { positionFlow(it) },
        liked,
        combine(player.canPlayOnDemand, users.currentUser) { onDemand, user -> onDemand == false || user?.product == Product.Free },
        combine(player.connection, player.sleepTimer) { c, s -> c to s },
    ) { playback, position, isLiked, freeNotice, (connection, sleep) ->
        PlayerUiState(playback, position, isLiked, freeNotice, connection, sleep)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayerUiState())


    private val _queue = MutableStateFlow<PlaybackQueue?>(null)
    val queue: StateFlow<PlaybackQueue?> = _queue.asStateFlow()

    private val _queueError = MutableStateFlow<Throwable?>(null)
    val queueError: StateFlow<Throwable?> = _queueError.asStateFlow()

    init {
        viewModelScope.launch {
            player.state
                .map { s -> LikeKey(s.track?.spotifyId?.takeIf { s.source != PlaybackSource.Local }, s.track?.media?.takeIf { s.source == PlaybackSource.Local && !it.isLive }?.mediaId) }
                .distinctUntilChanged()
                .collectLatest { key ->
                    liked.value = null
                    when {
                        key.spotifyId != null ->
                            liked.value = runCatching { library.areTracksSaved(listOf(key.spotifyId)).firstOrNull() }.getOrNull()
                        key.mediaId != null -> likedMedia.isLiked(key.mediaId).collect { liked.value = it }
                    }
                }
        }
    }

    private data class LikeKey(val spotifyId: String?, val mediaId: String?)

    /** Car/party voice control: runs what was said — a song, or "pause", "next", "2x speed". */
    fun runVoiceCommand(spoken: String, onDone: (com.spotineil.core.player.VoiceResult) -> Unit) {
        viewModelScope.launch { onDone(voice.run(spoken)) }
    }

    fun togglePlayPause() = player.togglePlayPause()

    /** Seeks [deltaMs] from the current position (the ±10 second player gestures). */
    fun seekBy(deltaMs: Long) {
        val target = player.state.value.estimatedPosition(System.currentTimeMillis()) + deltaMs
        player.seekTo(target.coerceAtLeast(0L))
    }

    /** What the customizable player gestures do (Settings → Playback → Player Gestures). */
    val gestureConfig: StateFlow<com.spotineil.core.model.GestureConfig> = settingsRepo.settings
        .map { it.gestures }
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.spotineil.core.model.GestureConfig())

    /** Which optional player buttons show, and the bottom row's order. */
    val playerButtons: StateFlow<com.spotineil.core.model.PlayerButtonLayout> = settingsRepo.settings
        .map { it.playerButtons }
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.spotineil.core.model.PlayerButtonLayout())

    /** The lyrics panel's look (Settings → Appearance → Lyrics appearance). */
    val lyricsAppearance: StateFlow<com.spotineil.core.model.LyricsAppearance> = settingsRepo.settings
        .map { it.lyricsAppearance }
        .stateIn(viewModelScope, SharingStarted.Eagerly, com.spotineil.core.model.LyricsAppearance())
    fun next() = player.next()
    fun previous() = player.previous()
    fun seekTo(ms: Long) = player.seekTo(ms)
    fun toggleShuffle() = player.toggleShuffle()
    fun cycleRepeat() = player.cycleRepeat()
    fun setSleepTimer(option: SleepTimerOption?) = player.setSleepTimer(option)

    /** Loud-listening reminder is showing. */
    val hearingWarning: StateFlow<Boolean> = player.hearingWarning
    fun dismissHearingWarning() = player.dismissHearingWarning()

    /** "Lower the volume" on the hearing reminder: half of the current cap. */
    fun lowerVolumeHalf() {
        viewModelScope.launch {
            player.setVolume((com.spotineil.core.player.HearingProtection.capFraction * 0.5f).coerceIn(0f, 1f))
        }
    }

    /** A–B repeat points of the current song (karaoke practice). */
    val abRepeat: StateFlow<com.spotineil.core.player.AbRepeatState> = player.abRepeat
    fun cycleAbRepeat() = player.cycleAbRepeat()
    fun clearAbRepeat() = player.clearAbRepeat()

    /** Karaoke: lead vocal removed from the song playing. */
    val voiceRemoval: kotlinx.coroutines.flow.StateFlow<com.spotineil.core.player.VoiceRemoval> = player.voiceRemoval

    val voiceModelDownloaded: Boolean get() = player.voiceModelDownloaded

    fun setKaraokeOpen(open: Boolean) = player.setKaraokeOpen(open)

    fun setVocalsRemoved(removed: Boolean) = player.setVocalsRemoved(removed)

    fun toggleLike() {
        val state = uiState.value
        val media = state.track?.media
        if (state.playback.source == PlaybackSource.Local && media != null) {
            if (media.isLive) return
            val target = !(liked.value ?: false)
            liked.value = target
            viewModelScope.launch { likedMedia.setLiked(media, target) }
            return
        }
        val id = state.track?.spotifyId ?: return
        val target = !(liked.value ?: false)
        liked.value = target
        viewModelScope.launch {
            runCatching { library.setTrackSaved(id, target) }.onFailure { liked.value = !target }
        }
    }


    fun loadQueue() = viewModelScope.launch {
        _queueError.value = null
        runCatching { player.queue() }
            .onSuccess { _queue.value = it }
            .onFailure { _queueError.value = it }
    }

    fun moveQueueItem(from: Int, to: Int) {
        val q = _queue.value ?: return
        if (!q.isReorderable) return
        val list = q.upcoming.toMutableList()
        if (from !in list.indices || to !in list.indices) return
        list.add(to, list.removeAt(from))
        _queue.value = q.copy(upcoming = list)
        player.moveQueueItem(from, to)
    }

    fun removeQueueItem(index: Int) {
        val q = _queue.value ?: return
        if (!q.isReorderable || index !in q.upcoming.indices) return
        _queue.value = q.copy(upcoming = q.upcoming.toMutableList().apply { removeAt(index) })
        player.removeQueueItem(index)
    }

    /** Jumps back to a song that already played; [index] is within `queue.history`. */
    fun playQueueItemHistory(index: Int) {
        viewModelScope.launch {
            player.playHistoryItem(index)
            loadQueue()
        }
    }

    /** Moves the selected upcoming songs to the top (or end) of the queue. */
    fun moveQueueSelectionToTop(selected: Set<Int>) = moveQueueSelection(selected, toEnd = false)
    fun moveQueueSelectionToEnd(selected: Set<Int>) = moveQueueSelection(selected, toEnd = true)

    private fun moveQueueSelection(selected: Set<Int>, toEnd: Boolean) {
        val q = _queue.value ?: return
        if (!q.isReorderable) return
        val valid = selected.filter { it in q.upcoming.indices }.toSet()
        if (valid.isEmpty()) return
        val steps = com.spotineil.core.model.selectedMoveSteps(q.upcoming.size, valid, toEnd)
        val moved = if (toEnd) com.spotineil.core.model.moveSelectedToEnd(q.upcoming, valid)
            else com.spotineil.core.model.moveSelectedToTop(q.upcoming, valid)
        if (moved != q.upcoming) _queue.value = q.copy(upcoming = moved)
        steps.forEach { (from, to) -> player.moveQueueItem(from, to) }
    }

    /** Removes the selected upcoming songs (highest index first so the lower ones stay valid). */
    fun removeQueueSelection(selected: Set<Int>) {
        val q = _queue.value ?: return
        if (!q.isReorderable) return
        val valid = selected.filter { it in q.upcoming.indices }.toSet()
        if (valid.isEmpty()) return
        _queue.value = q.copy(upcoming = com.spotineil.core.model.removeSelected(q.upcoming, valid))
        valid.sortedDescending().forEach { player.removeQueueItem(it) }
    }

    /** Saves the current song and everything after it as a new playlist. */
    fun saveQueueAsPlaylist(name: String, done: () -> Unit) {
        val q = _queue.value ?: return
        val songs = (listOfNotNull(q.current) + q.upcoming).mapNotNull { it.media }.filterNot { it.isLive }
        if (songs.isEmpty()) return
        viewModelScope.launch { userPlaylists.get().create(name, songs); done() }
    }
}

sealed interface LyricsUiState {
    data object Idle : LyricsUiState
    data object Loading : LyricsUiState
    data object NotAvailable : LyricsUiState
    data class Loaded(val lyrics: Lyrics) : LyricsUiState
}

@HiltViewModel
class LyricsViewModel @Inject constructor(
    private val player: PlaybackController,
    private val repository: LyricsRepository,
    private val translator: com.spotineil.core.data.repository.LyricsTranslator,
    private val sync: com.spotineil.core.data.repository.LyricsSyncRepository,
    private val json: kotlinx.serialization.json.Json,
) : ViewModel() {

    /** This song's manual sync offset (ms; positive shows lines later), saved per song. */
    val offsetMs: StateFlow<Long> = combine(
        player.state.map { it.track?.uri }.distinctUntilChanged(),
        sync.offsets,
    ) { uri, offsets -> uri?.let { offsets[it] ?: 0L } ?: 0L }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    fun setOffsetAbsolute(offsetMs: Long) {
        val uri = player.state.value.track?.uri ?: return
        viewModelScope.launch { sync.setOffset(uri, offsetMs) }
    }

    fun shiftOffset(deltaMs: Long) = setOffsetAbsolute(offsetMs.value + deltaMs)

    fun resetOffset() = setOffsetAbsolute(0L)

    /** The personal collection of saved lyric lines, newest first. */
    val savedLines: StateFlow<List<com.spotineil.core.model.SavedLyricLine>> = sync.savedLines
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Saves one line from the song playing now into the collection. */
    fun saveLine(line: com.spotineil.core.model.LyricLine) {
        val track = player.state.value.track ?: return
        val entry = com.spotineil.core.model.SavedLyricLine(
            text = line.text,
            timeMs = line.timeMs,
            title = track.name,
            artist = track.artists,
            artworkUrl = track.imageUrl,
            mediaId = track.uri,
            mediaJson = track.media?.let { media ->
                runCatching { json.encodeToString(com.spotineil.core.model.PlayableMedia.serializer(), media) }.getOrNull()
            },
            createdAtEpochMs = System.currentTimeMillis(),
        )
        viewModelScope.launch { sync.saveLine(entry) }
    }

    fun deleteSavedLine(entry: com.spotineil.core.model.SavedLyricLine) {
        viewModelScope.launch { sync.deleteLine(entry.createdAtEpochMs) }
    }

    /** Plays the song a saved line came from (when its media was kept). */
    fun playSavedLine(entry: com.spotineil.core.model.SavedLyricLine) {
        val media = entry.mediaJson?.let { text ->
            runCatching { json.decodeFromString(com.spotineil.core.model.PlayableMedia.serializer(), text) }.getOrNull()
        } ?: return
        player.playMedia(listOf(media), 0)
    }

    val state: StateFlow<LyricsUiState> = player.state
        .map { it.track }
        .distinctUntilChanged { a, b -> a?.uri == b?.uri && a?.durationMs == b?.durationMs }
        .flatMapLatest { track ->
            flow {
                if (track == null || track.isEpisode || track.name.isBlank()) {
                    emit(LyricsUiState.Idle)
                    return@flow
                }
                emit(LyricsUiState.Loading)
                val query = LyricsQuery(
                    trackName = track.name,
                    artistName = track.artists.substringBefore(',').trim(),
                    albumName = track.album.takeIf { it.isNotBlank() },
                    // For a 30 s preview, match against the full song's length.
                    durationMs = track.lyricsDurationMs,
                    videoId = track.media?.youtubeVideoId,
                )
                val lyrics = runCatching { repository.lyrics(query) }.getOrNull()
                    // A preview starts somewhere in the middle of the song, so line timings wouldn't
                    // line up: show the words without syncing.
                    ?.let { if (track.isPreview && it.isSynced) it.copy(isSynced = false) else it }
                emit(if (lyrics == null) LyricsUiState.NotAvailable else LyricsUiState.Loaded(lyrics))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LyricsUiState.Idle)

    private val translateOn = MutableStateFlow(false)
    val isTranslating: StateFlow<Boolean> = translateOn.asStateFlow()

    /** Translated lines (same count as the lyrics) while "Translate" is on; follows the song. */
    val translation: StateFlow<TranslationState> = kotlinx.coroutines.flow.combine(state, translateOn) { s, on -> s to on }
        .flatMapLatest { (s, on) ->
            flow {
                val lyrics = (s as? LyricsUiState.Loaded)?.lyrics
                if (!on || lyrics == null || lyrics.isInstrumental) {
                    emit(TranslationState.Off)
                    return@flow
                }
                emit(TranslationState.Loading)
                val target = translator.targetLanguage()
                val result = runCatching { translator.translate(lyrics.lines.map { it.text }, target) }.getOrNull()
                emit(
                    when {
                        result == null -> TranslationState.Failed
                        result.sourceLanguage?.substringBefore('-') == target -> TranslationState.SameLanguage
                        else -> TranslationState.Shown(result.lines)
                    },
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TranslationState.Off)

    fun toggleTranslate() { translateOn.value = !translateOn.value }
}

sealed interface TranslationState {
    data object Off : TranslationState
    data object Loading : TranslationState
    data object Failed : TranslationState
    /** The song is already in your language. */
    data object SameLanguage : TranslationState
    data class Shown(val lines: List<String>) : TranslationState
}
