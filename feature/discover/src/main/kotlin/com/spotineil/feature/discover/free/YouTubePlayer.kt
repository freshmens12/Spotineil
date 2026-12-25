@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.spotineil.feature.discover.free

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import android.view.ViewGroup
import com.spotineil.core.designsystem.theme.LocalPipState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.repository.DefaultYouTubeRepository
import com.spotineil.core.data.repository.LastFmRepository
import com.spotineil.core.data.repository.LikedMediaRepository
import com.spotineil.core.data.repository.LyricsQuery
import com.spotineil.core.data.repository.LyricsRepository
import com.spotineil.core.data.repository.LyricsSyncRepository
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.data.repository.YouTubeRepository
import com.spotineil.core.data.repository.isBy
import com.spotineil.core.model.CoverStyle
import com.spotineil.core.model.PlayerButtonKey
import com.spotineil.core.model.RepeatMode
import com.spotineil.core.model.SpotineilException
import com.spotineil.core.model.StreamTrack
import com.spotineil.core.player.local.PartyGate
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.receiveAsFlow
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.component.formatDuration
import com.spotineil.core.designsystem.component.rememberDominantColor
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.core.model.Lyrics
import com.spotineil.core.model.YouTubeVideo
import com.spotineil.core.model.toPlayable
import com.spotineil.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.delay
import com.spotineil.core.model.YOUTUBE_MEDIA_PREFIX
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class YouTubePlayerUiState(
    val queue: List<YouTubeVideo> = emptyList(),
    val index: Int = 0,
    val isLiked: Boolean = false,
    val lyrics: Lyrics? = null,
) {
    val current: YouTubeVideo? get() = queue.getOrNull(index)
    val hasNext: Boolean get() = index < queue.lastIndex
    val hasPrevious: Boolean get() = index > 0
}

/** What the player is busy with (shows a spinner on the matching button). */
enum class YouTubeBusy { None, Radio, Similar }

sealed interface YouTubePlayerEvent {
    data class Message(val text: Int, val arg: String? = null) : YouTubePlayerEvent
    /** Similar songs started on a free source: leave the YouTube screen. */
    data object LeftForFreeSource : YouTubePlayerEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class YouTubePlayerViewModel @Inject constructor(
    private val freePlayer: FreePlayer,
    private val liked: LikedMediaRepository,
    private val lyricsRepository: LyricsRepository,
    private val youTube: YouTubeRepository,
    private val lastFm: LastFmRepository,
    private val downloader: com.spotineil.core.player.youtube.YouTubeDownloader,
    private val settingsRepo: SettingsRepository,
    private val lyricsSync: LyricsSyncRepository,
    private val autoplayBlocks: com.spotineil.core.data.repository.AutoplayBlockRepository,
) : ViewModel() {

    /** The cover style, player buttons and lyrics look (Settings), for the Immersive layout. */
    val userSettings: StateFlow<com.spotineil.core.model.UserSettings> = settingsRepo.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.spotineil.core.model.UserSettings())

    private val _busy = MutableStateFlow(YouTubeBusy.None)
    val busy: StateFlow<YouTubeBusy> = _busy.asStateFlow()
    private val _events = Channel<YouTubePlayerEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /** The last song ended while Up next was still being fetched: play on when it arrives. */
    private var waitingForNext = false

    private val currentVideo = combine(freePlayer.youTubeQueue, freePlayer.youTubeIndex) { q, i -> q.getOrNull(i) }
        .distinctUntilChanged()

    private val lyrics = currentVideo.mapLatest { v ->
        v ?: return@mapLatest null
        // Lyrics are matched by song, artist and length.
        runCatching { lyricsRepository.lyrics(LyricsQuery(v.songTitle, v.artist, null, v.durationMs, v.id)) }.getOrNull()
    }

    private val isLiked = currentVideo.flatMapLatest { v -> if (v == null) flowOf(false) else liked.isLiked(v.toPlayable().mediaId) }

    /** This song's manual lyrics sync shift in ms (0 when the song is in sync already). */
    val lyricsOffsetMs: StateFlow<Long> = currentVideo.flatMapLatest { v ->
        if (v == null) flowOf(0L) else lyricsSync.offsetFor(v.toPlayable().mediaId)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val state: StateFlow<YouTubePlayerUiState> = combine(freePlayer.youTubeQueue, freePlayer.youTubeIndex, isLiked, lyrics) { q, i, l, ly ->
        YouTubePlayerUiState(q, i, l, ly)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YouTubePlayerUiState(freePlayer.youTubeQueue.value, freePlayer.youTubeIndex.value))

    /** Position of the current song in the audio player (0 while another item is playing). */
    val positionMs: StateFlow<Long> = flow {
        while (true) {
            val playback = freePlayer.playback.value
            val id = state.value.current?.let { YOUTUBE_MEDIA_PREFIX + it.id }
            emit(if (id != null && playback.track?.uri == id) playback.estimatedPosition(System.currentTimeMillis()) else 0L)
            // Often enough for the lyric line to change on time.
            delay(250)
        }
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val isPlaying: StateFlow<Boolean> = freePlayer.playback.map { it.isPlaying }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val isBuffering: StateFlow<Boolean> = freePlayer.playback.map { it.isBuffering }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val isLoading: StateFlow<Boolean> = freePlayer.playback.map { it.isLoading }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val playback: StateFlow<com.spotineil.core.model.PlaybackState> = freePlayer.playback
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.spotineil.core.model.PlaybackState())

    val durationMs: StateFlow<Long> = freePlayer.playback.map { it.track?.durationMs ?: 0L }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    init {
        // Play on as soon as the next songs arrive after the last one ended. ("Continue
        // listening" positions are saved by FreePlayer itself now, so Immersive keeps them too.)
        viewModelScope.launch {
            state.collect {
                if (waitingForNext && it.hasNext) {
                    waitingForNext = false
                    freePlayer.nextYouTube()
                }
            }
        }
    }

    fun saveNow() = freePlayer.saveYouTubePosition(positionMs.value)


    /** Where to start [videoId]: the remembered position when continuing, else the beginning. */
    fun startPositionMs(videoId: String): Long = freePlayer.takeResumePosition(videoId)

    fun togglePlayPause() = freePlayer.togglePlayPause()
    fun seekTo(ms: Long) = freePlayer.seekTo(ms)

    fun toggleShuffle() = freePlayer.toggleShuffle()
    fun cycleRepeat() = freePlayer.cycleRepeat()

    fun next() {
        if (state.value.hasNext) freePlayer.nextYouTube() else waitingForNext = true
    }
    fun previous() = freePlayer.previousYouTube()
    fun select(i: Int) {
        waitingForNext = false
        freePlayer.selectYouTube(i)
    }

    /** Saves [song] as an audio file in Music/Spotineil. */
    fun download(song: YouTubeVideo, format: com.spotineil.core.model.DownloadFormat?) {
        downloader.download(song.toPlayable(), format)
    }

    fun toggleLike() {
        val v = state.value.current ?: return
        viewModelScope.launch { liked.setLiked(v.toPlayable(), !state.value.isLiked) }
    }

    /** "Don't play this artist": keeps the artist out of radio, Play similar and autoplay. */
    fun blockCurrentArtist() {
        val v = state.value.current ?: return
        viewModelScope.launch {
            autoplayBlocks.blockArtist(v.artist)
            _events.send(YouTubePlayerEvent.Message(R.string.autoplay_blocked))
        }
    }

    /** "Don't play this song": keeps this song out of radio, Play similar and autoplay. */
    fun blockCurrentSong() {
        val v = state.value.current ?: return
        viewModelScope.launch {
            autoplayBlocks.blockSong(v.toPlayable())
            _events.send(YouTubePlayerEvent.Message(R.string.autoplay_blocked))
        }
    }

    /** "Start radio": replace Up next with songs by this artist and similar artists. */
    fun startRadio() {
        val seed = state.value.current ?: return
        if (_busy.value != YouTubeBusy.None) return
        viewModelScope.launch { loadRadio(seed, manual = true) }
    }

    private suspend fun loadRadio(seed: YouTubeVideo, manual: Boolean) {
        if (manual) _busy.value = YouTubeBusy.Radio
        try {
            val similar = runCatching { lastFm.similarArtists(seed.artist, limit = 6) }.getOrDefault(emptyList())
            val songs = autoplayBlocks.filterVideos(youTube.radio(seed, similar.take(DefaultYouTubeRepository.RADIO_ARTISTS - 1)))
            if (songs.isEmpty()) {
                if (manual) _events.send(YouTubePlayerEvent.Message(R.string.yt_radio_empty))
                return
            }
            // Only replace Up next if we're still on the song the station was made for.
            if (freePlayer.youTubeQueue.value.getOrNull(freePlayer.youTubeIndex.value)?.id != seed.id) return
            freePlayer.setYouTubeUpNext(songs)
            if (manual) _events.send(YouTubePlayerEvent.Message(R.string.yt_radio_started, seed.artist))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (manual) _events.send(YouTubePlayerEvent.Message(R.string.yt_radio_empty))
        } finally {
            if (manual) _busy.value = YouTubeBusy.None
        }
    }

    /**
     * "Play similar": a new queue of songs by artists that sound like this one (never the same
     * artist again), starting right away. Use "Start radio" to also keep this artist's songs.
     */
    fun playSimilar() {
        val seed = state.value.current ?: return
        if (_busy.value != YouTubeBusy.None) return
        viewModelScope.launch {
            _busy.value = YouTubeBusy.Similar
            try {
                val similar = runCatching { lastFm.similarArtists(seed.artist, limit = 8) }.getOrDefault(emptyList())
                    .filterNot { it.equals(seed.artist, ignoreCase = true) }
                val songs = if (similar.isEmpty()) emptyList() else {
                    autoplayBlocks.filterVideos(youTube.radio(seed, similar.take(DefaultYouTubeRepository.RADIO_ARTISTS)))
                        .filterNot { it.isBy(seed.artist) }
                        .take(40)
                }
                if (songs.isEmpty()) {
                    _events.send(YouTubePlayerEvent.Message(R.string.yt_similar_empty))
                    return@launch
                }
                freePlayer.playYouTube(songs, 0)
                _events.send(YouTubePlayerEvent.Message(R.string.yt_similar_started, seed.artist))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _events.send(YouTubePlayerEvent.Message(R.string.yt_similar_empty))
            } finally {
                _busy.value = YouTubeBusy.None
            }
        }
    }
}

@Composable
fun YouTubePlayerScreen(nav: FreeNavigation, viewModel: YouTubePlayerViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val position by viewModel.positionMs.collectAsStateWithLifecycle()
    val duration by viewModel.durationMs.collectAsStateWithLifecycle()
    val playing by viewModel.isPlaying.collectAsStateWithLifecycle()
    val buffering by viewModel.isBuffering.collectAsStateWithLifecycle()
    val loading by viewModel.isLoading.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val video = state.current
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val userSettings by viewModel.userSettings.collectAsStateWithLifecycle()
    val lyricsOffset by viewModel.lyricsOffsetMs.collectAsStateWithLifecycle()
    val immersive = userSettings.coverStyle == CoverStyle.Immersive
    val effectiveDuration = duration.takeIf { it > 0 } ?: video?.durationMs ?: 0L
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    var immersiveFull by remember { mutableStateOf(false) }
    val partyLocked by PartyGate.locked.collectAsStateWithLifecycle()
    val density = LocalDensity.current
    val hysteresisPx = remember(density) { with(density) { 32.dp.roundToPx() } }
    var coverBottomPx by remember { mutableIntStateOf(Int.MAX_VALUE) }
    var headerBottomPx by remember { mutableIntStateOf(0) }
    var showTop by remember { mutableStateOf(false) }
    // The cover must be fully past the header line before the top bar appears, and fully back by
    // a margin before it goes. Immersive is a fixed full-screen layout (nothing scrolls), so the
    // bar never shows there.
    LaunchedEffect(coverBottomPx, headerBottomPx, immersive, userSettings.showCoverAtTopOnScroll) {
        showTop = when {
            immersive || !userSettings.showCoverAtTopOnScroll -> false
            coverBottomPx <= headerBottomPx - hysteresisPx / 4 -> true
            coverBottomPx >= headerBottomPx + hysteresisPx -> false
            else -> showTop
        }
    }
    val hiResUrl = com.spotineil.core.ui.rememberHiResArtwork(video?.thumbnailUrl)
    fun scrollToTop() {
        scope.launch { scrollState.animateScrollTo(0) }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is YouTubePlayerEvent.Message -> nav.onMessage(context.getString(event.text, event.arg.orEmpty()))
                YouTubePlayerEvent.LeftForFreeSource -> nav.onBack()
            }
        }
    }

    // Continuing a saved session: jump to where it stopped.
    LaunchedEffect(video?.id) {
        val v = video ?: return@LaunchedEffect
        val startMs = viewModel.startPositionMs(v.id)
        if (startMs > 0) viewModel.seekTo(startMs)
    }

    // Leaving the screen: remember the spot for "Continue listening".
    DisposableEffect(Unit) { onDispose { viewModel.saveNow() } }

    // Like music apps: Previous restarts the song after the first 3 seconds.
    val canRestart = position > RESTART_THRESHOLD_MS

    val background = MaterialTheme.colorScheme.background
    val dominant by rememberDominantColor(video?.thumbnailUrl, MaterialTheme.colorScheme.surfaceContainerHigh)
    // The song the download sheet was opened for: it stays that one when the next song starts.
    var downloading by remember { mutableStateOf<YouTubeVideo?>(null) }
    downloading?.let { picked ->
        com.spotineil.core.ui.VideoDownloadSheet(
            remember(picked) { picked.toPlayable() },
            onDismiss = { downloading = null },
            onSong = { format -> viewModel.download(picked, format) },
        )
    }
    var addToPlaylist by remember { mutableStateOf(false) }
    if (addToPlaylist && video != null) {
        com.spotineil.core.ui.AddToPlaylistSheet(listOf(video.toPlayable()), onDismiss = { addToPlaylist = false }, onMessage = nav.onMessage)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(dominant.copy(alpha = 0.85f), background, background))),
    ) {
      if (immersive) {
          ImmersiveFixedLayout(
              video = video,
              hiResUrl = hiResUrl,
              isPlaying = playing,
              buffering = buffering,
              loading = loading,
              index = state.index,
              hasPrevious = state.hasPrevious,
              hasNext = state.hasNext,
              canRestart = canRestart,
              isLiked = state.isLiked,
              lyrics = state.lyrics,
              positionMs = position,
              offsetMs = lyricsOffset,
              durationMs = effectiveDuration,
              layout = userSettings.playerButtons,
              shuffle = playback.shuffle,
              repeat = playback.repeat,
              partyLocked = partyLocked,
              onBack = nav.onBack,
              onArtist = { nav.onArtist(it, null, null) },
              onAddToPlaylist = { addToPlaylist = true },
              onDownload = { downloading = video },
              onToggleLike = viewModel::toggleLike,
              onOpenFullScreen = { immersiveFull = true },
              onSeek = { if (!partyLocked) viewModel.seekTo(it) },
              onPrevious = viewModel::previous,
              onTogglePlayPause = viewModel::togglePlayPause,
              onNext = viewModel::next,
              onToggleShuffle = viewModel::toggleShuffle,
              onCycleRepeat = viewModel::cycleRepeat,
          )
      } else {
      Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .statusBarsPadding()
                .padding(4.dp)
                .onGloballyPositioned { headerBottomPx = it.boundsInRoot().bottom.toInt() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = nav.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.free_back)) }
            Text(stringResource(R.string.yt_now_playing), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            com.spotineil.core.ui.SongVideoSwitch(Modifier.padding(end = 12.dp))
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(bottom = LocalBottomContentPadding.current + 16.dp),
        ) {
            // Inside the scrolling area: a pinned cover would sit on top of the lyrics as they scroll by.
            Box(Modifier.onGloballyPositioned { coverBottomPx = it.boundsInRoot().bottom.toInt() }) {
                ArtworkFrame(
                    video,
                    isPlaying = playing || buffering || loading,
                    index = state.index,
                    onNext = viewModel::next.takeIf { state.hasNext },
                    onPrevious = viewModel::previous.takeIf { state.hasPrevious || canRestart },
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        video?.songTitle.orEmpty(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        video?.artist.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.clickable(enabled = video != null) { video?.let { nav.onArtist(it.artist, null, null) } },
                    )
                }
                IconButton(onClick = { addToPlaylist = true }, enabled = video != null) {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.yt_add_to_playlist))
                }
                IconButton(onClick = { downloading = video }, enabled = video != null, modifier = Modifier.testTag("yt_download")) {
                    Icon(Icons.Rounded.Download, stringResource(com.spotineil.core.ui.R.string.ui_download))
                }
                IconButton(onClick = viewModel::toggleLike, modifier = Modifier.testTag("yt_like")) {
                    Icon(
                        if (state.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        stringResource(if (state.isLiked) R.string.yt_unlike else R.string.yt_like),
                        tint = if (state.isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            // The line being sung (as on the lock screen); tap it for all the lyrics.
            com.spotineil.core.ui.LyricPeek(
                state.lyrics,
                position,
                onClick = nav.onLyrics,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 4.dp),
            )

            SeekBar(
                positionMs = position,
                durationMs = effectiveDuration,
                onSeek = viewModel::seekTo,
                songKey = video?.id,
            )

            YouTubePlaybackControls(
                loading = loading,
                playing = playing,
                buffering = buffering,
                hasPrevious = state.hasPrevious,
                hasNext = state.hasNext,
                canRestart = canRestart,
                onPrevious = viewModel::previous,
                onTogglePlayPause = viewModel::togglePlayPause,
                onNext = viewModel::next,
            )

            // Start radio (same + similar artists) and Play similar (more songs in the same style).
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlayerActionButton(
                    icon = Icons.Rounded.Radio,
                    label = stringResource(R.string.yt_start_radio),
                    loading = busy == YouTubeBusy.Radio,
                    enabled = busy == YouTubeBusy.None && video != null,
                    onClick = viewModel::startRadio,
                    modifier = Modifier.weight(1f).testTag("yt_start_radio"),
                )
                PlayerActionButton(
                    icon = Icons.Rounded.Headphones,
                    label = stringResource(R.string.yt_play_similar),
                    loading = busy == YouTubeBusy.Similar,
                    enabled = busy == YouTubeBusy.None && video != null,
                    onClick = viewModel::playSimilar,
                    modifier = Modifier.weight(1f).testTag("yt_play_similar"),
                )
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                androidx.compose.material3.TextButton(
                    onClick = viewModel::blockCurrentArtist,
                    enabled = video != null,
                    modifier = Modifier.weight(1f).testTag("yt_block_artist"),
                ) {
                    Text(stringResource(R.string.autoplay_block_artist), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                androidx.compose.material3.TextButton(
                    onClick = viewModel::blockCurrentSong,
                    enabled = video != null,
                    modifier = Modifier.weight(1f).testTag("yt_block_song"),
                ) {
                    Text(stringResource(R.string.autoplay_block_song), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (state.queue.size > 1) {
                Text(
                    stringResource(R.string.yt_up_next),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                state.queue.forEachIndexed { i, v ->
                    YouTubeRow(v, isCurrent = i == state.index, onClick = { viewModel.select(i) })
                }
            }
        }
      }
      }

      // The mini-player bar at the top once the cover has scrolled away. It is hidden while the
      // Immersive full-screen lyrics are open, so it never shows with another player.
      TopPlayerElement(
          visible = showTop && !immersiveFull,
          imageUrl = video?.thumbnailUrl,
          title = video?.songTitle.orEmpty(),
          artist = video?.artist.orEmpty(),
          isPlaying = playing || buffering,
          positionMs = position,
          durationMs = effectiveDuration,
          transportLocked = partyLocked,
          headerBottom = with(density) { headerBottomPx.toDp() },
          onPlayPause = { if (!partyLocked) viewModel.togglePlayPause() },
          onNext = { if (!partyLocked) viewModel.next() },
          onScrollToTop = ::scrollToTop,
      )
    }

    if (immersive && immersiveFull) {
        com.spotineil.core.ui.ImmersiveFullScreenLyrics(
            imageUrl = hiResUrl,
            title = video?.songTitle,
            artist = video?.artist,
            lyrics = state.lyrics,
            positionMs = position,
            offsetMs = lyricsOffset,
            appearance = userSettings.lyricsAppearance,
            isPlaying = playing || buffering,
            transportLocked = partyLocked,
            onSeek = { if (!partyLocked) viewModel.seekTo(it) },
            onSeekBy = { delta -> if (!partyLocked) viewModel.seekTo((position + delta).coerceAtLeast(0L)) },
            onTogglePlayPause = { if (!partyLocked) viewModel.togglePlayPause() },
            onNext = viewModel::next.takeIf { state.hasNext },
            onPrevious = viewModel::previous.takeIf { state.hasPrevious || canRestart },
            onClose = { immersiveFull = false },
        )
    }
}

/**
 * Immersive as a fixed full-screen layout (never scrolls): the artwork or music video fills the
 * whole screen behind everything, and the header plus the bottom controls sit inside it over a
 * dark foot scrim, sized by the screen itself. The cover is the back layer; the column over it
 * has no handlers of its own except on its buttons, so taps, swipes and long-presses on the empty
 * artwork still reach the cover (tap toggles the video, swipe skips, long-press opens the sheet).
 */
@Composable
private fun ImmersiveFixedLayout(
    video: YouTubeVideo?,
    hiResUrl: String?,
    isPlaying: Boolean,
    buffering: Boolean,
    loading: Boolean,
    index: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    canRestart: Boolean,
    isLiked: Boolean,
    lyrics: Lyrics?,
    positionMs: Long,
    offsetMs: Long,
    durationMs: Long,
    layout: com.spotineil.core.model.PlayerButtonLayout,
    shuffle: Boolean,
    repeat: RepeatMode,
    partyLocked: Boolean,
    onBack: () -> Unit,
    onArtist: (String) -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onToggleLike: () -> Unit,
    onOpenFullScreen: () -> Unit,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
) {
    Box(Modifier.fillMaxSize().clipToBounds()) {
        com.spotineil.core.ui.NowPlayingCover(
            songKey = video?.id,
            imageUrl = hiResUrl,
            contentDescription = null,
            isPlaying = isPlaying || buffering || loading,
            modifier = Modifier.fillMaxSize(),
            shape = RectangleShape,
            index = index,
            onSwipeNext = onNext.takeIf { hasNext && !partyLocked },
            onSwipePrevious = onPrevious.takeIf { (hasPrevious || canRestart) && !partyLocked },
            title = video?.songTitle,
            artist = video?.artist,
            fill = true,
        )
        // Shade the top (header) and the foot (controls) so the words stay readable over any artwork.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        Color.Black.copy(alpha = 0.35f),
                        Color.Transparent,
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.55f),
                        Color.Black.copy(alpha = 0.82f),
                    ),
                ),
            ),
        )
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.statusBarsPadding().padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.free_back), tint = Color.White)
                }
                Text(
                    stringResource(R.string.yt_now_playing),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Spacer(Modifier.weight(1f))
                com.spotineil.core.ui.SongVideoSwitch(Modifier.padding(end = 12.dp))
            }

            Spacer(Modifier.weight(1f))

            Column(
                // Above the app's bottom bar (Home/Search/Your Library), which is drawn over this
                // screen: LocalBottomContentPadding already includes the system navigation inset.
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = LocalBottomContentPadding.current + 8.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            video?.songTitle.orEmpty(),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("yt_immersive_title"),
                        )
                        Text(
                            video?.artist.orEmpty(),
                            style = MaterialTheme.typography.bodyLarge,
                            color = Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(enabled = video != null) { video?.let { onArtist(it.artist) } },
                        )
                    }
                    if (PlayerButtonKey.AddToPlaylist !in layout.hidden) {
                        IconButton(onClick = onAddToPlaylist, enabled = video != null, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.yt_add_to_playlist), tint = Color.White)
                        }
                    }
                    if (PlayerButtonKey.Download !in layout.hidden) {
                        IconButton(onClick = onDownload, enabled = video != null, modifier = Modifier.testTag("yt_download").size(40.dp)) {
                            Icon(Icons.Rounded.Download, stringResource(com.spotineil.core.ui.R.string.ui_download), tint = Color.White)
                        }
                    }
                    if (PlayerButtonKey.Like !in layout.hidden) {
                        IconButton(onClick = onToggleLike, enabled = video != null, modifier = Modifier.testTag("yt_like").size(40.dp)) {
                            Icon(
                                if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                stringResource(if (isLiked) R.string.yt_unlike else R.string.yt_like),
                                tint = if (isLiked) MaterialTheme.colorScheme.primary else Color.White,
                            )
                        }
                    }
                    if (PlayerButtonKey.Lyrics !in layout.hidden) {
                        IconButton(onClick = onOpenFullScreen, modifier = Modifier.testTag("yt_immersive_lyrics").size(40.dp)) {
                            Icon(Icons.Rounded.Lyrics, stringResource(R.string.yt_lyrics), tint = Color.White)
                        }
                    }
                    IconButton(onClick = onOpenFullScreen, modifier = Modifier.testTag("yt_immersive_fullscreen").size(40.dp)) {
                        Icon(Icons.Rounded.Fullscreen, stringResource(com.spotineil.core.ui.R.string.ui_video_full_screen), tint = Color.White)
                    }
                }

                com.spotineil.core.ui.LyricPeek(
                    lyrics,
                    positionMs,
                    onClick = onOpenFullScreen,
                    offsetMs = offsetMs,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                )

                SeekBar(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    onSeek = onSeek,
                    enabled = !partyLocked,
                    songKey = video?.id,
                    onDark = true,
                )

                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (PlayerButtonKey.Shuffle !in layout.hidden) {
                        IconButton(onClick = onToggleShuffle, enabled = !partyLocked, modifier = Modifier.size(44.dp).testTag("yt_immersive_shuffle")) {
                            Icon(
                                Icons.Rounded.Shuffle, stringResource(R.string.yt_shuffle),
                                tint = if (shuffle) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    IconButton(onClick = onPrevious, enabled = !partyLocked && (hasPrevious || canRestart), modifier = Modifier.size(56.dp).testTag("yt_immersive_previous")) {
                        Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.yt_previous), tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                    FilledIconButton(
                        onClick = onTogglePlayPause,
                        enabled = !partyLocked,
                        modifier = Modifier.size(64.dp).testTag("yt_play_pause"),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black,
                            disabledContainerColor = Color.White.copy(alpha = 0.5f),
                        ),
                    ) {
                        if (loading) {
                            CircularProgressIndicator(color = Color.Black, strokeWidth = 4.dp, modifier = Modifier.size(36.dp))
                        } else {
                            Icon(
                                if (isPlaying || buffering) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                stringResource(if (isPlaying || buffering) R.string.yt_pause else R.string.free_play),
                                modifier = Modifier.size(36.dp),
                            )
                        }
                    }
                    IconButton(onClick = onNext, enabled = !partyLocked && hasNext, modifier = Modifier.size(56.dp).testTag("yt_immersive_next")) {
                        Icon(Icons.Rounded.SkipNext, stringResource(R.string.yt_next), tint = Color.White, modifier = Modifier.size(36.dp))
                    }
                    if (PlayerButtonKey.Repeat !in layout.hidden) {
                        IconButton(onClick = onCycleRepeat, enabled = !partyLocked, modifier = Modifier.size(44.dp).testTag("yt_immersive_repeat")) {
                            Icon(
                                if (repeat == RepeatMode.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                stringResource(R.string.yt_repeat),
                                tint = if (repeat != RepeatMode.Off) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The album art: a square cover that slides to the next song and can be swiped to skip. */
@Composable
private fun ArtworkFrame(
    video: YouTubeVideo?,
    isPlaying: Boolean,
    index: Int,
    onNext: (() -> Unit)?,
    onPrevious: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val side = (maxWidth * 0.82f).coerceAtMost(340.dp)
        com.spotineil.core.ui.NowPlayingCover(
            songKey = video?.id,
            imageUrl = video?.thumbnailUrl,
            contentDescription = null,
            isPlaying = isPlaying,
            modifier = Modifier.size(side),
            shape = RoundedCornerShape(10.dp),
            index = index,
            onSwipeNext = onNext,
            onSwipePrevious = onPrevious,
            title = video?.songTitle,
            artist = video?.artist,
            // Music videos use the whole width of the screen.
            videoOverhang = (maxWidth - side) / 2,
        )
    }
}


private const val RESTART_THRESHOLD_MS = 3_000L

@Composable
private fun PlayerActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(icon, null, Modifier.size(18.dp))
        }
        Text(label, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeek: (Long) -> Unit,
    enabled: Boolean = true,
    songKey: Any? = null,
    /** White on the dark Immersive scrim instead of the theme colours. */
    onDark: Boolean = false,
) {
    // Keyed by song: a drag left over from the last song must not seek the next one.
    var dragging by remember(songKey) { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Slider(
                value = fraction,
                onValueChange = { dragging = it },
                onValueChangeFinished = {
                    dragging?.let { onSeek((it * durationMs).toLong()) }
                    dragging = null
                },
                enabled = durationMs > 0 && enabled,
                colors = if (onDark) {
                    SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.35f),
                    )
                } else {
                    SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.onSurface,
                        activeTrackColor = MaterialTheme.colorScheme.onSurface,
                        inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                    )
                },
                modifier = Modifier.testTag("yt_seek"),
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            Text(formatDuration((fraction * durationMs).toLong()), style = MaterialTheme.typography.labelSmall, color = if (onDark) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(formatDuration(durationMs), style = MaterialTheme.typography.labelSmall, color = if (onDark) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A YouTube song in a list: thumbnail, title, "artist • YouTube • 3:45". */
@Composable
internal fun YouTubeRow(video: YouTubeVideo, isCurrent: Boolean, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val longClick = onLongClick ?: com.spotineil.core.ui.LocalSongMenu.current?.let { open -> { open(video.toPlayable()) } }
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = longClick).padding(start = 16.dp, end = if (longClick != null) 4.dp else 16.dp, top = 6.dp, bottom = 6.dp).testTag("yt_${video.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            CoverImage(video.thumbnailUrl, null, Modifier.size(48.dp))
            if (isCurrent) Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                video.songTitle,
                style = MaterialTheme.typography.titleSmall,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOf(
                    video.artist,
                    stringResource(if (video.isTopic) R.string.yt_kind_song else R.string.yt_kind_video),
                    if (video.durationMs > 0) formatDuration(video.durationMs) else "",
                ).filter { it.isNotBlank() }.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        com.spotineil.core.ui.SongMenuButton(longClick)
    }
}





