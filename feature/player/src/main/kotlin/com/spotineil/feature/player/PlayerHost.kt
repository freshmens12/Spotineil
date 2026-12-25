package com.spotineil.feature.player

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import com.spotineil.core.player.message
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.spotineil.core.model.FloatRect
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Mini player docked above the bottom navigation that expands into the full player with a
 * shared-element transition on the artwork and title.
 *
 * @param miniPlayerModifier positions the collapsed player (e.g. bottom padding for the nav bar).
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PlayerHost(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onArtistClick: (String) -> Unit,
    onAlbumClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    miniPlayerModifier: Modifier = Modifier,
    /** Space kept clear at the bottom for the floating mini player (the nav bar's height). */
    floatingBottomReserve: androidx.compose.ui.unit.Dp = 88.dp,
    /** True to open on the lyrics (the line on another Now playing screen was tapped). */
    openLyrics: Boolean = false,
    onLyricsOpened: () -> Unit = {},
    viewModel: PlayerViewModel = hiltViewModel(),
    lyricsViewModel: LyricsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var karaoke by rememberSaveable { mutableStateOf(false) }
    var carMode by rememberSaveable { mutableStateOf(false) }
    // Party mode: the big car-mode controls, with skipping behind a passcode.
    var partyMode by rememberSaveable { mutableStateOf(false) }
    var partyCode by rememberSaveable { mutableStateOf<String?>(null) }
    var partyLocked by rememberSaveable { mutableStateOf(false) }
    var passcodeAsk by rememberSaveable { mutableStateOf<String?>(null) }
    // Opened by a customizable player gesture (cover sheet / visualizer section).
    var coverSheetSection by remember { mutableStateOf<com.spotineil.core.ui.CoverSheetSection?>(null) }
    var immersiveFull by rememberSaveable { mutableStateOf(false) }
    // Where the floating bar was tapped, so the full player grows out of that exact spot
    // (the docked bottom player keeps the plain shared-element fade). Cleared on collapse.
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var expandRect by remember { mutableStateOf<FloatRect?>(null) }
    val originProgress = remember { Animatable(1f) }
    androidx.compose.runtime.LaunchedEffect(expanded, expandRect) {
        if (expanded && expandRect != null) {
            originProgress.snapTo(0f)
            originProgress.animateTo(1f, tween(320))
        } else {
            originProgress.snapTo(1f)
            if (!expanded) expandRect = null
        }
    }
    // Outside controls (notification, lock screen, Bluetooth, Auto, widgets) read this lock
    // through the session player; the passcode itself never leaves this screen.
    androidx.compose.runtime.LaunchedEffect(partyMode, partyLocked) {
        com.spotineil.core.player.local.PartyGate.setLocked(partyMode && partyLocked)
    }
    // The Quick Settings party tile asks the expanded player to start party mode (and its
    // passcode "set" dialog) once a song is showing.
    val partyStartRequested by com.spotineil.core.player.local.PartyGate.startRequested.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(partyStartRequested, expanded, state.hasTrack) {
        if (partyStartRequested && expanded && state.hasTrack) {
            partyMode = true
            passcodeAsk = "set"
            com.spotineil.core.player.local.PartyGate.consumeStartRequest()
        }
    }
    // Car/party voice control: the phone's speech recogniser hands back what was said, and the
    // player does it — a song ("play Summer Crush") or a control ("pause", "forward 10 seconds",
    // "2x speed"). Nothing is recorded or sent anywhere by Spotineil itself.
    val voiceContext = androidx.compose.ui.platform.LocalContext.current
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val said = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!said.isNullOrBlank()) {
            viewModel.runVoiceCommand(said) { done ->
                android.widget.Toast.makeText(voiceContext, done.message(voiceContext), android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    val launchVoiceSearch: () -> Unit = {
        runCatching {
            voiceLauncher.launch(
                Intent().apply {
                    action = RecognizerIntent.ACTION_RECOGNIZE_SPEECH
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PROMPT, voiceContext.getString(R.string.player_voice_prompt))
                },
            )
        }.onFailure {
            android.widget.Toast.makeText(voiceContext, R.string.player_voice_unavailable, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    androidx.compose.runtime.LaunchedEffect(openLyrics) {
        if (openLyrics) {
            showLyrics = true
            onLyricsOpened()
        }
    }

    if (!state.hasTrack) return
    BackHandler(enabled = expanded) { onExpandedChange(false) }

    // Loud-listening reminder (Settings → Playback → Hearing warning): shows over the full player.
    val hearingWarning by viewModel.hearingWarning.collectAsStateWithLifecycle()
    if (hearingWarning && expanded) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { viewModel.dismissHearingWarning() },
            title = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.player_hearing_title)) },
            text = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.player_hearing_message)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    viewModel.lowerVolumeHalf()
                    viewModel.dismissHearingWarning()
                }) { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.player_hearing_lower)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { viewModel.dismissHearingWarning() }) {
                    androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.player_hearing_ok))
                }
            },
        )
    }

    val actions = PlayerActions(
        onTogglePlay = viewModel::togglePlayPause,
        onNext = viewModel::next,
        onPrevious = viewModel::previous,
        onSeek = viewModel::seekTo,
        onShuffle = viewModel::toggleShuffle,
        onRepeat = viewModel::cycleRepeat,
        onLike = viewModel::toggleLike,
        onCollapse = { onExpandedChange(false) },
        onExpand = { onExpandedChange(true) },
        onShowQueue = { sheet = "queue" },
        onShowDevices = { sheet = "devices" },
        onShowSleepTimer = { sheet = "sleep" },
        onToggleLyrics = { showLyrics = !showLyrics },
        onAddToPlaylist = state.track?.media?.takeIf { !it.isLive }?.let { { sheet = "playlist" } },
        onCarMode = { carMode = true },
        onPartyMode = { partyMode = true; passcodeAsk = "set" },
        onArtistClick = {
            state.track?.artistUri?.substringAfterLast(':')?.let { onExpandedChange(false); onArtistClick(it) }
        },
        onAlbumClick = {
            state.track?.albumUri?.substringAfterLast(':')?.let { onExpandedChange(false); onAlbumClick(it) }
        },
        onOpenLyrics = { showLyrics = true },
        onSeekBy = viewModel::seekBy,
        onOpenCoverSheet = { coverSheetSection = it },
    )

    SharedTransitionLayout(modifier.onSizeChanged { containerSize = it }) {
        AnimatedContent(
            targetState = expanded,
            transitionSpec = { fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith fadeOut(spring(stiffness = Spring.StiffnessMediumLow)) },
            label = "player",
        ) { isExpanded ->
            val artwork = Modifier.sharedElement(
                rememberSharedContentState(key = "artwork"),
                animatedVisibilityScope = this@AnimatedContent,
                boundsTransform = { _, _ -> spring(dampingRatio = 0.85f, stiffness = 380f) },
            )
            val title = Modifier.sharedBounds(
                rememberSharedContentState(key = "title"),
                animatedVisibilityScope = this@AnimatedContent,
            )
            val fromRect = expandRect
            val origin = if (fromRect != null && containerSize.width > 0 && containerSize.height > 0) {
                TransformOrigin(
                    ((fromRect.left + fromRect.width / 2f) / containerSize.width).coerceIn(0f, 1f),
                    ((fromRect.top + fromRect.height / 2f) / containerSize.height).coerceIn(0f, 1f),
                )
            } else {
                TransformOrigin.Center
            }
            val originScale = if (fromRect == null) 1f else 0.82f + 0.18f * originProgress.value
            if (isExpanded) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        transformOrigin = origin
                        scaleX = originScale
                        scaleY = originScale
                    },
                ) {
                FullPlayer(
                    state = state,
                    actions = actions,
                    gestures = viewModel.gestureConfig.collectAsStateWithLifecycle().value,
                    skipSegment = viewModel.savedSkipSegment.collectAsStateWithLifecycle().value,
                    onSaveSkipSegment = viewModel::saveSkipSegment,
                    buttonLayout = viewModel.playerButtons.collectAsStateWithLifecycle().value,
                    showLyrics = showLyrics,
                    lyricsContent = {
                        val lyrics by lyricsViewModel.state.collectAsStateWithLifecycle()
                        val context = androidx.compose.ui.platform.LocalContext.current
                        val saveLyrics = com.spotineil.core.ui.rememberLyricsSaver()
                        LyricsPanel(
                            lyrics,
                            state.positionMs,
                            viewModel::seekTo,
                            onShareLine = { line -> shareLyricLine(context, line, state.track?.name.orEmpty(), state.track?.artists.orEmpty()) },
                            onKaraoke = { karaoke = true },
                            offsetMs = lyricsViewModel.offsetMs.collectAsStateWithLifecycle().value,
                            onOffsetChange = lyricsViewModel::setOffsetAbsolute,
                            onSaveLine = { line -> lyricsViewModel.saveLine(line) },
                            onShowSavedLines = { sheet = "savedlyrics" },
                            appearance = viewModel.lyricsAppearance.collectAsStateWithLifecycle().value,
                            translation = lyricsViewModel.translation.collectAsStateWithLifecycle().value,
                            onTranslate = lyricsViewModel::toggleTranslate,
                            onDownload = { loaded -> saveLyrics(loaded, state.track?.name.orEmpty(), state.track?.artists.orEmpty()) },
                        )
                    },
                    artworkModifier = artwork,
                    titleModifier = title,
                    lyricPeek = {
                        val lyrics by lyricsViewModel.state.collectAsStateWithLifecycle()
                        com.spotineil.core.ui.LyricPeek(
                            (lyrics as? LyricsUiState.Loaded)?.lyrics,
                            state.positionMs,
                            onClick = { showLyrics = true },
                            modifier = Modifier.padding(top = 8.dp),
                            offsetMs = lyricsViewModel.offsetMs.collectAsStateWithLifecycle().value,
                        )
                    },
                    onImmersiveFullScreen = { immersiveFull = true },
                )
                }
            } else {
                val displayMode by viewModel.miniPlayerDisplay.collectAsStateWithLifecycle()
                if (displayMode == com.spotineil.core.model.MiniPlayerDisplay.Bottom) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                        MiniPlayer(state, actions, miniPlayerModifier, artworkModifier = artwork, titleModifier = title)
                    }
                } else {
                    val fraction by viewModel.floatingFraction.collectAsStateWithLifecycle()
                    FloatingMiniPlayer(
                        state = state,
                        actions = actions,
                        mode = displayMode,
                        artworkModifier = artwork,
                        titleModifier = title,
                        bottomReserve = floatingBottomReserve,
                        savedFraction = fraction,
                        onDrop = viewModel::settleFloatingDrop,
                        onRectChanged = viewModel::reportFloatingRect,
                        onHidden = viewModel::clearFloatingRect,
                        onOpenPlayer = { rect -> expandRect = rect; onExpandedChange(true) },
                    )
                }
            }
        }
    }


    if (karaoke && expanded) {
        val lyrics by lyricsViewModel.state.collectAsStateWithLifecycle()
        // Stays open across songs (so vocals stay off); a song without lyrics just says so.
        val loaded = (lyrics as? LyricsUiState.Loaded)?.lyrics?.takeUnless { it.isInstrumental }
        run {
            KaraokeScreen(
                lyrics = loaded,
                lyricsLoading = lyrics is LyricsUiState.Loading || lyrics is LyricsUiState.Idle,
                positionMs = state.positionMs,
                durationMs = state.track?.durationMs ?: 0L,
                title = state.track?.name.orEmpty(),
                artist = state.track?.artists.orEmpty(),
                imageUrl = state.track?.imageUrl,
                isPlaying = state.playback.isPlaying,
                isLoading = state.playback.isLoading,
                onTogglePlay = viewModel::togglePlayPause,
                onClose = { karaoke = false },
                voiceRemoval = viewModel.voiceRemoval.collectAsStateWithLifecycle().value,
                voiceModelDownloaded = { viewModel.voiceModelDownloaded },
                onKaraokeOpen = viewModel::setKaraokeOpen,
                onVocalsRemovedChange = viewModel::setVocalsRemoved,
                abRepeat = viewModel.abRepeat.collectAsStateWithLifecycle().value,
                onCycleAbRepeat = viewModel::cycleAbRepeat,
                onClearAbRepeat = viewModel::clearAbRepeat,
            )
        }
    }

    if (immersiveFull && expanded) {
        val immersiveLyrics by lyricsViewModel.state.collectAsStateWithLifecycle()
        val immersiveGateLocked by com.spotineil.core.player.local.PartyGate.locked.collectAsStateWithLifecycle()
        val restrictions = state.playback.restrictions
        com.spotineil.core.ui.ImmersiveFullScreenLyrics(
            imageUrl = com.spotineil.core.ui.rememberHiResArtwork(state.track?.imageUrl),
            title = state.track?.name,
            artist = state.track?.artists,
            lyrics = (immersiveLyrics as? LyricsUiState.Loaded)?.lyrics,
            positionMs = state.positionMs,
            offsetMs = lyricsViewModel.offsetMs.collectAsStateWithLifecycle().value,
            appearance = viewModel.lyricsAppearance.collectAsStateWithLifecycle().value,
            isPlaying = state.playback.isPlaying,
            transportLocked = immersiveGateLocked,
            onSeek = viewModel::seekTo,
            onSeekBy = viewModel::seekBy.takeIf { restrictions.canSeek && !immersiveGateLocked },
            onTogglePlayPause = viewModel::togglePlayPause,
            onNext = viewModel::next.takeIf { restrictions.canSkipNext },
            onPrevious = viewModel::previous.takeIf { restrictions.canSkipPrevious || state.positionMs > 3_000L },
            onClose = { immersiveFull = false },
        )
    }

    if (carMode && expanded) {
        CarModeScreen(
            title = state.track?.name.orEmpty(),
            artist = state.track?.artists.orEmpty(),
            imageUrl = state.track?.imageUrl,
            isPlaying = state.playback.isPlaying,
            isLoading = state.playback.isLoading,
            isLiked = state.isLiked.takeIf { state.canLike },
            onPrevious = viewModel::previous,
            onTogglePlay = viewModel::togglePlayPause,
            onNext = viewModel::next,
            onLike = viewModel::toggleLike,
            onClose = { carMode = false },
            onVoiceClick = launchVoiceSearch,
        )
    }
    if (partyMode && expanded) {
        CarModeScreen(
            title = state.track?.name.orEmpty(),
            artist = state.track?.artists.orEmpty(),
            imageUrl = state.track?.imageUrl,
            isPlaying = state.playback.isPlaying,
            isLoading = state.playback.isLoading,
            isLiked = state.isLiked.takeIf { state.canLike },
            onPrevious = viewModel::previous,
            onTogglePlay = viewModel::togglePlayPause,
            onNext = viewModel::next,
            onLike = viewModel::toggleLike,
            // Leaving a locked party needs the passcode too, or the lock only guards skipping.
            onClose = {
                if (partyLocked) {
                    passcodeAsk = "exit"
                } else {
                    partyMode = false
                    partyCode = null
                    partyLocked = false
                }
            },
            heading = androidx.compose.ui.res.stringResource(R.string.player_party_mode),
            locked = partyLocked,
            onLockClick = {
                when {
                    partyCode == null -> passcodeAsk = "set"
                    partyLocked -> passcodeAsk = "unlock"
                    else -> partyLocked = true
                }
            },
            onVoiceClick = launchVoiceSearch,
        )
    }

    when (passcodeAsk) {
        "set" -> PasscodeDialog(
            message = androidx.compose.ui.res.stringResource(R.string.player_party_set_code),
            onDismiss = { passcodeAsk = null; partyLocked = partyCode != null },
            onSubmit = { code ->
                partyCode = code
                partyLocked = true
                passcodeAsk = null
                true
            },
        )
        "unlock" -> PasscodeDialog(
            message = androidx.compose.ui.res.stringResource(R.string.player_party_enter_code),
            onDismiss = { passcodeAsk = null },
            onSubmit = { code ->
                if (code != partyCode) {
                    false
                } else {
                    partyLocked = false
                    passcodeAsk = null
                    true
                }
            },
        )
        "exit" -> PasscodeDialog(
            message = androidx.compose.ui.res.stringResource(R.string.player_party_exit_code),
            onDismiss = { passcodeAsk = null },
            onSubmit = { code ->
                if (code != partyCode) {
                    false
                } else {
                    partyMode = false
                    partyCode = null
                    partyLocked = false
                    passcodeAsk = null
                    true
                }
            },
        )
    }

    when (sheet) {
        "queue" -> QueueSheet(viewModel) { sheet = null }
        "devices" -> DevicesSheet(onDismiss = { sheet = null })
        "playlist" -> state.track?.media?.let { media ->
            val context = androidx.compose.ui.platform.LocalContext.current
            com.spotineil.core.ui.AddToPlaylistSheet(
                listOf(media),
                onDismiss = { sheet = null },
                onMessage = { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show() },
            )
        }
        "sleep" -> SleepTimerSheet(state.sleepTimer, viewModel::setSleepTimer) { sheet = null }
        "savedlyrics" -> SavedLyricsSheet(lyricsViewModel) { sheet = null }
    }

    // A customizable gesture asked for the cover style/visualizer sheet.
    coverSheetSection?.let { section ->
        com.spotineil.core.ui.CoverStyleSheet(
            previewImageUrl = state.track?.imageUrl,
            onDismiss = { coverSheetSection = null },
            initialSection = section,
        )
    }
}
