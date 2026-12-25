@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.spotineil.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import com.spotineil.core.designsystem.theme.LocalGlass
import com.spotineil.core.designsystem.theme.glassPanel
import com.spotineil.core.designsystem.theme.opaqueBackground
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.component.formatDuration
import com.spotineil.core.designsystem.component.rememberDominantColor
import com.spotineil.core.model.RepeatMode
import com.spotineil.core.ui.FreeTierNotice


data class PlayerActions(
    val onTogglePlay: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val onSeek: (Long) -> Unit = {},
    val onShuffle: () -> Unit = {},
    val onRepeat: () -> Unit = {},
    val onLike: () -> Unit = {},
    val onCollapse: () -> Unit = {},
    val onExpand: () -> Unit = {},
    val onShowQueue: () -> Unit = {},
    val onShowDevices: () -> Unit = {},
    val onShowSleepTimer: () -> Unit = {},
    val onToggleLyrics: () -> Unit = {},
    val onAddToPlaylist: (() -> Unit)? = null,
    val onCarMode: (() -> Unit)? = null,
    /** Opens party mode: car mode's big controls, with skipping behind an optional passcode. */
    val onPartyMode: (() -> Unit)? = null,
    val onArtistClick: () -> Unit = {},
    val onAlbumClick: () -> Unit = {},
    /** Opens the lyrics panel (not a toggle): used by the customizable swipe-up gesture. */
    val onOpenLyrics: () -> Unit = {},
    /** Seeks by a relative amount (the ±10 second gestures). */
    val onSeekBy: (Long) -> Unit = {},
    /** Opens the cover style/visualizer sheet on the given section. */
    val onOpenCoverSheet: (com.spotineil.core.ui.CoverSheetSection) -> Unit = {},
)

/** Docked above the bottom navigation. Tap or swipe up to expand. */
@Composable
fun MiniPlayer(
    state: PlayerUiState,
    actions: PlayerActions,
    modifier: Modifier = Modifier,
    artworkModifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
) {
    val track = state.track ?: return
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val dominant by rememberDominantColor(track.imageUrl, surface)
    // A deep, artwork-tinted bar (like the screenshot): dark enough for white text on any cover.
    // over artwork, always light
    val tint = lerp(dominant.copy(alpha = 1f), Color.Black, 0.45f)
    val glass = LocalGlass.current
    val shape = RoundedCornerShape(if (glass) 20.dp else 8.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .heightIn(min = 60.dp)
            // Soft glass: a frosted panel; otherwise the artwork-tinted bar.
            .then(if (glass) Modifier.glassPanel(shape, fill = 0.14f, scrim = 0.94f) else Modifier.clip(shape).background(tint))
            .clickable(onClick = actions.onExpand)
            .pointerInput(Unit) {
                detectVerticalDragGestures { _, dragAmount -> if (dragAmount < -12) actions.onExpand() }
            }
            .testTag("mini_player"),
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CoverImage(track.imageUrl, null, artworkModifier.size(44.dp), shape = RoundedCornerShape(6.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = titleModifier,
                )
                Text(
                    listOfNotNull(track.artists, state.playback.deviceName).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.canLike) {
                IconButton(onClick = actions.onLike, modifier = Modifier.testTag("mini_like")) {
                    val liked = state.isLiked == true
                    Icon(
                        if (liked) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline,
                        stringResource(if (liked) R.string.player_unlike else R.string.player_like),
                        tint = if (liked) MaterialTheme.colorScheme.primary else Color.White,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
            IconButton(onClick = actions.onTogglePlay, modifier = Modifier.testTag("mini_play_pause")) {
                if (state.playback.isLoading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(32.dp),
                    )
                } else {
                    Icon(
                        if (state.playback.isPlaying || state.playback.isBuffering) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        stringResource(if (state.playback.isPlaying || state.playback.isBuffering) R.string.player_pause else R.string.player_play),
                        tint = Color.White,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
        LinearProgressIndicator(
            progress = { state.progress },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp).height(2.dp),
            color = Color.White,
            trackColor = Color.White.copy(alpha = 0.22f),
            drawStopIndicator = {},
            gapSize = 0.dp,
        )
    }
}

@Composable
private fun LikeIcon(liked: Boolean) {
    Icon(
        if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
        stringResource(if (liked) R.string.player_unlike else R.string.player_like),
        tint = if (liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    )
}

/** Stateless full-screen player; shared-element modifiers are injected by the host. */
@Composable
fun FullPlayer(
    state: PlayerUiState,
    actions: PlayerActions,
    showLyrics: Boolean,
    lyricsContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    artworkModifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
    /** The line being sung, under the song's name while the cover shows (tapping it opens the lyrics). */
    lyricPeek: (@Composable () -> Unit)? = null,
    /** What the customizable player gestures do (Settings → Playback → Player Gestures). */
    gestures: com.spotineil.core.model.GestureConfig = com.spotineil.core.model.GestureConfig(),
    /** This song's saved intro/outro skip setting, shown in the overflow dialog. */
    skipSegment: com.spotineil.core.model.SkipSegment? = null,
    /** Saves (or with null, clears) this song's intro/outro skip setting. */
    onSaveSkipSegment: (com.spotineil.core.model.SkipSegment?) -> Unit = {},
    /** Which optional buttons show, and the bottom row's order (Settings → Player Buttons). */
    buttonLayout: com.spotineil.core.model.PlayerButtonLayout = com.spotineil.core.model.PlayerButtonLayout(),
    /** Opens the Immersive landscape full-screen lyrics; null hides its button. */
    onImmersiveFullScreen: (() -> Unit)? = null,
) {
    val track = state.track
    val background = opaqueBackground()
    val dominant by rememberDominantColor(track?.imageUrl, MaterialTheme.colorScheme.surfaceContainerHigh)
    // Next / Previous also tell the cover which way to slide.
    val skip = com.spotineil.core.ui.rememberSkipDirection()
    val controlActions = remember(actions, skip) {
        actions.copy(
            onNext = { skip.next(); actions.onNext() },
            onPrevious = { skip.previous(); actions.onPrevious() },
        )
    }
    val restrictions = state.playback.restrictions
    // Immersive is this same layout with the cover filling the space edge to edge (sharper art);
    // every button and gesture below stays shared with the other styles.
    val immersive = com.spotineil.core.ui.LocalCoverStyle.current == com.spotineil.core.model.CoverStyle.Immersive
    val hiResUrl = com.spotineil.core.ui.rememberHiResArtwork(track?.imageUrl)

    var menuOpen by remember { mutableStateOf(false) }
    var skipDialogOpen by remember { mutableStateOf(false) }
    // A music video playing in Immersive fills the screen on its own: no dark shade over it.
    var videoShowing by remember { mutableStateOf(false) }
    // In Immersive, tapping the playing video hides the whole player overlay (header, title,
    // lyric line, seek bar, buttons, full-screen button); tapping again brings it all back.
    // It starts shown (the title and lyric line must be there when a video starts) and shows
    // again when the video stops or the song changes.
    var videoUiHidden by remember { mutableStateOf(false) }
    val hideVideoUi = immersive && videoShowing && videoUiHidden
    LaunchedEffect(videoShowing, track?.uri) { videoUiHidden = false }
    val shadeAlpha by androidx.compose.animation.core.animateFloatAsState(
        if (videoShowing) 0f else 1f,
        androidx.compose.animation.core.tween(150),
        label = "immersive shade",
    )

    // One runner for every customizable gesture (double-taps, swipes, long-press via the cover).
    fun runGestureAction(action: com.spotineil.core.model.GestureAction) {
        when (action) {
            com.spotineil.core.model.GestureAction.None -> Unit
            com.spotineil.core.model.GestureAction.Like -> if (state.canLike) actions.onLike()
            com.spotineil.core.model.GestureAction.OpenLyrics -> actions.onOpenLyrics()
            com.spotineil.core.model.GestureAction.Minimize -> actions.onCollapse()
            com.spotineil.core.model.GestureAction.Forward10 -> actions.onSeekBy(10_000L)
            com.spotineil.core.model.GestureAction.Back10 -> actions.onSeekBy(-10_000L)
            com.spotineil.core.model.GestureAction.Next -> if (restrictions.canSkipNext) controlActions.onNext()
            com.spotineil.core.model.GestureAction.Previous -> if (restrictions.canSkipPrevious) controlActions.onPrevious()
            com.spotineil.core.model.GestureAction.TogglePlayPause -> actions.onTogglePlay()
            com.spotineil.core.model.GestureAction.CoverSheet ->
                actions.onOpenCoverSheet(com.spotineil.core.ui.CoverSheetSection.Style)
            com.spotineil.core.model.GestureAction.Visualizer ->
                actions.onOpenCoverSheet(com.spotineil.core.ui.CoverSheetSection.Visualizer)
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(background)
            .pointerInput(gestures) {
                // Swipe up/down on the player, once per gesture past a clear threshold.
                // Sideways cover swipes still skip, handled by the cover itself.
                var totalY = 0f
                var fired = false
                detectDragGestures(
                    onDragStart = { totalY = 0f; fired = false },
                    onDrag = { _, dragAmount ->
                        totalY += dragAmount.y
                        if (!fired && kotlin.math.abs(totalY) > 72.dp.toPx()) {
                            fired = true
                            if (totalY < 0) runGestureAction(gestures.swipeUp) else runGestureAction(gestures.swipeDown)
                        }
                    },
                )
            }
            .testTag("full_player"),
    ) {
        if (immersive) {
            // The artwork/video fills the whole screen behind the transparent player column.
            // The column's empty areas (the cover box below is just space then) have no pointer
            // handlers of their own, so taps, swipes, double-taps and long-presses land here.
            com.spotineil.core.ui.NowPlayingCover(
                songKey = track?.uri,
                imageUrl = hiResUrl,
                contentDescription = track?.album,
                isPlaying = state.playback.isPlaying,
                modifier = Modifier.fillMaxSize(),
                shape = androidx.compose.ui.graphics.RectangleShape,
                direction = skip,
                onSwipeNext = actions.onNext.takeIf { restrictions.canSkipNext },
                onSwipePrevious = actions.onPrevious.takeIf { restrictions.canSkipPrevious },
                title = track?.name,
                artist = track?.artists,
                album = track?.album,
                fill = true,
                onVideoShowing = { videoShowing = it },
                showNoVideoMessage = true,
                onVideoTap = { videoUiHidden = !videoUiHidden },
                onCoverDoubleTap = if (
                    gestures.doubleTapArtwork == com.spotineil.core.model.GestureAction.None &&
                        gestures.doubleTapRight == com.spotineil.core.model.GestureAction.None
                ) {
                    null
                } else {
                    { rightSide ->
                        runGestureAction(
                            if (rightSide) gestures.doubleTapRight else gestures.doubleTapArtwork,
                        )
                    }
                },
                coverSheetInitialSection = if (gestures.longPressArtwork == com.spotineil.core.model.GestureAction.Visualizer) {
                    com.spotineil.core.ui.CoverSheetSection.Visualizer
                } else {
                    com.spotineil.core.ui.CoverSheetSection.Style
                },
                longPressOpensSheet = gestures.longPressArtwork == com.spotineil.core.model.GestureAction.CoverSheet ||
                    gestures.longPressArtwork == com.spotineil.core.model.GestureAction.Visualizer,
                onCoverLongPress = if (gestures.longPressArtwork == com.spotineil.core.model.GestureAction.None) {
                    null
                } else {
                    { runGestureAction(gestures.longPressArtwork) }
                },
            )
            // Shade top (header) and foot (controls) so the words stay readable over any artwork.
            // Fades out while a music video plays, so the video keeps its own colours.
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.35f * shadeAlpha),
                            Color.Transparent,
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.55f * shadeAlpha),
                            Color.Black.copy(alpha = 0.8f * shadeAlpha),
                        ),
                    ),
                ),
            )
        } else {
            // Blurred artwork backdrop (blur is applied on Android 12+; older versions show the gradient only).
            CoverImage(
                track?.imageUrl, null,
                Modifier.fillMaxSize().blur(80.dp).alpha(0.35f),
                shape = androidx.compose.ui.graphics.RectangleShape,
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(dominant.copy(alpha = 0.85f), background.copy(alpha = 0.9f), background)),
                ),
            )
        }

        // In Immersive the column sits on the artwork, so its text and icons go white over the scrim.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides
                if (immersive) Color.White else MaterialTheme.colorScheme.onSurface,
        ) {
        AnimatedVisibility(
            visible = !hideVideoUi,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(250)),
        ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = actions.onCollapse) {
                    Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.player_collapse), Modifier.size(32.dp))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    // One line each: beside up to five buttons this column is narrow on most phones.
                    Text(stringResource(R.string.player_now_playing), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    state.playback.deviceName?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (com.spotineil.core.model.PlayerButtonKey.CarMode !in buttonLayout.hidden) {
                    actions.onCarMode?.let { car ->
                        IconButton(onClick = car) { Icon(Icons.Rounded.DirectionsCar, stringResource(R.string.player_car_mode)) }
                    }
                }
                if (com.spotineil.core.model.PlayerButtonKey.PartyMode !in buttonLayout.hidden) {
                    actions.onPartyMode?.let { party ->
                        IconButton(onClick = party) { Icon(Icons.Rounded.Celebration, stringResource(R.string.player_party_mode)) }
                    }
                }
                if (com.spotineil.core.model.PlayerButtonKey.SleepTimer !in buttonLayout.hidden) {
                    IconButton(onClick = actions.onShowSleepTimer) {
                        Icon(
                            Icons.Rounded.Bedtime,
                            stringResource(R.string.player_sleep_timer),
                            tint = if (state.sleepTimer.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, stringResource(R.string.player_skip_settings))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.player_skip_settings)) },
                            onClick = { menuOpen = false; skipDialogOpen = true },
                        )
                    }
                }
            }
            // Its own row: beside up to five header buttons it had ~75 dp and "Video" wrapped letter by letter.
            if (!showLyrics) {
                Box(Modifier.fillMaxWidth()) {
                    Box(Modifier.align(Alignment.Center)) {
                        com.spotineil.core.ui.SongVideoSwitch()
                    }
                    if (onImmersiveFullScreen != null) {
                        IconButton(
                            onClick = onImmersiveFullScreen,
                            modifier = Modifier.align(Alignment.CenterEnd).testTag("player_immersive_fullscreen"),
                        ) {
                            Icon(Icons.Rounded.Fullscreen, stringResource(com.spotineil.core.ui.R.string.ui_video_full_screen))
                        }
                    }
                }
            }
            if (skipDialogOpen) {
                SkipSegmentDialog(
                    durationMs = track?.durationMs ?: 0L,
                    initial = skipSegment,
                    onSave = { segment ->
                        onSaveSkipSegment(segment)
                        skipDialogOpen = false
                    },
                    onClear = {
                        onSaveSkipSegment(null)
                        skipDialogOpen = false
                    },
                    onDismiss = { skipDialogOpen = false },
                )
            }

            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (showLyrics) {
                    lyricsContent()
                } else if (!immersive) {
                    com.spotineil.core.ui.NowPlayingCover(
                        songKey = track?.uri,
                        imageUrl = track?.imageUrl,
                        contentDescription = track?.album,
                        isPlaying = state.playback.isPlaying,
                        modifier = artworkModifier.fillMaxWidth().aspectRatio(1f),
                        shape = MaterialTheme.shapes.medium,
                        direction = skip,
                        onSwipeNext = actions.onNext.takeIf { restrictions.canSkipNext },
                        onSwipePrevious = actions.onPrevious.takeIf { restrictions.canSkipPrevious },
                        title = track?.name,
                        artist = track?.artists,
                        album = track?.album,
                        // Music videos use the whole width of the screen (past this page's padding).
                        videoOverhang = 24.dp,
                        onCoverDoubleTap = if (
                            gestures.doubleTapArtwork == com.spotineil.core.model.GestureAction.None &&
                            gestures.doubleTapRight == com.spotineil.core.model.GestureAction.None
                        ) {
                            null
                        } else {
                            { rightSide ->
                                runGestureAction(
                                    if (rightSide) gestures.doubleTapRight else gestures.doubleTapArtwork,
                                )
                            }
                        },
                        coverSheetInitialSection = if (gestures.longPressArtwork == com.spotineil.core.model.GestureAction.Visualizer) {
                            com.spotineil.core.ui.CoverSheetSection.Visualizer
                        } else {
                            com.spotineil.core.ui.CoverSheetSection.Style
                        },
                        longPressOpensSheet = gestures.longPressArtwork == com.spotineil.core.model.GestureAction.CoverSheet ||
                            gestures.longPressArtwork == com.spotineil.core.model.GestureAction.Visualizer,
                        // Any other long-press choice (Like, Next, Lyrics…) used to do nothing.
                        onCoverLongPress = if (gestures.longPressArtwork == com.spotineil.core.model.GestureAction.None) {
                            null
                        } else {
                            { runGestureAction(gestures.longPressArtwork) }
                        },
                    )
                }
            }

            if (state.showFreeNotice) FreeTierNotice(Modifier.padding(vertical = 4.dp))

            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        track?.name.orEmpty(),
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = titleModifier.clickable(enabled = track?.albumUri != null, onClick = actions.onAlbumClick),
                    )
                    Text(
                        track?.artists.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(enabled = track?.artistUri != null, onClick = actions.onArtistClick),
                    )
                }
                // Songs from YouTube Music: the song or its music video, like on the cover.
                if (state.playback.source == com.spotineil.core.model.PlaybackSource.Local &&
                    com.spotineil.core.model.PlayerButtonKey.Download !in buttonLayout.hidden
                ) {
                    com.spotineil.core.ui.SongDownloadButton(track?.media?.takeIf { !it.isLive })
                }
                if (state.canLike && com.spotineil.core.model.PlayerButtonKey.Like !in buttonLayout.hidden) {
                    IconButton(onClick = actions.onLike, Modifier.testTag("like_button")) { LikeIcon(state.isLiked == true) }
                }
            }
            if (!showLyrics) lyricPeek?.invoke()

            SeekBar(state, actions.onSeek)
            Controls(state, controlActions, buttonLayout)

            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The customizable bottom row: order and visibility from Settings → Player Buttons.
                buttonLayout.bottomRowOrder
                    .filter { it !in buttonLayout.hidden }
                    .forEach { button ->
                        when (button) {
                            com.spotineil.core.model.PlayerButtonKey.Devices ->
                                IconButton(onClick = actions.onShowDevices) {
                                    Icon(Icons.Rounded.Devices, stringResource(R.string.player_devices))
                                }
                            com.spotineil.core.model.PlayerButtonKey.Lyrics ->
                                IconButton(onClick = actions.onToggleLyrics, modifier = Modifier.testTag("lyrics_toggle")) {
                                    Icon(
                                        Icons.Rounded.Lyrics,
                                        stringResource(R.string.player_lyrics),
                                        tint = if (showLyrics) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            com.spotineil.core.model.PlayerButtonKey.AddToPlaylist ->
                                actions.onAddToPlaylist?.let { add ->
                                    IconButton(onClick = add) {
                                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.player_add_to_playlist))
                                    }
                                }
                            com.spotineil.core.model.PlayerButtonKey.Queue ->
                                IconButton(onClick = actions.onShowQueue) {
                                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.player_queue))
                                }
                            else -> Unit
                        }
                    }
            }
        }
        }
        // Tapping a playing video in Immersive hides every control; only the song's name,
        // artist and the line being sung stay, at the bottom over the video.
        AnimatedVisibility(
            visible = hideVideoUi,
            modifier = Modifier.fillMaxSize(),
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(250)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.75f),
                            ),
                        ),
                    )
                    .testTag("immersive_video_caption"),
                contentAlignment = Alignment.BottomStart,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                ) {
                    Text(
                        track?.name.orEmpty(),
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // over artwork, always light
                    Text(
                        track?.artists.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    lyricPeek?.invoke()
                }
            }
        }
        }
    }
}

/**
 * Per-song intro/outro skip editor (the Now playing overflow menu). Sliders pick the intro
 * length to jump over and the timestamp the outro starts at; Clear forgets the song's
 * setting so the global defaults apply again. Unknown-length streams (live) disable both.
 */
@Composable
private fun SkipSegmentDialog(
    durationMs: Long,
    initial: com.spotineil.core.model.SkipSegment?,
    onSave: (com.spotineil.core.model.SkipSegment) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    val durationSec = (durationMs / 1000L).toFloat().coerceAtLeast(0f)
    var introSec by remember(initial) {
        androidx.compose.runtime.mutableFloatStateOf((initial?.introMs ?: 0L).toFloat() / 1000f)
    }
    var outroSec by remember(initial) {
        androidx.compose.runtime.mutableFloatStateOf((initial?.outroStartMs ?: 0L).toFloat() / 1000f)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_skip_settings)) },
        text = {
            Column {
                Text(
                    stringResource(R.string.player_skip_intro, formatDuration((introSec * 1000).toLong())),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = introSec,
                    // Smooth, rounded to whole seconds: a tick per second drew hundreds of dots.
                    onValueChange = { introSec = kotlin.math.round(it) },
                    valueRange = 0f..180f,
                    enabled = durationMs > 0,
                    modifier = Modifier.testTag("skip_intro_slider"),
                )
                Text(
                    stringResource(R.string.player_skip_outro, formatDuration((outroSec * 1000).toLong())),
                    style = MaterialTheme.typography.labelLarge,
                )
                Slider(
                    value = outroSec.coerceAtMost(durationSec),
                    onValueChange = { outroSec = kotlin.math.round(it) },
                    valueRange = 0f..durationSec,
                    enabled = durationMs > 0,
                    modifier = Modifier.testTag("skip_outro_slider"),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    com.spotineil.core.model.SkipSegment(
                        introMs = (introSec * 1000).toLong(),
                        outroStartMs = (outroSec * 1000).toLong(),
                    ),
                )
            }) {
                Text(stringResource(R.string.player_skip_save))
            }
        },
        dismissButton = {
            Row {
                if (initial != null) {
                    TextButton(onClick = onClear) { Text(stringResource(R.string.player_skip_clear)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            }
        },
    )
}

@Composable
private fun SeekBar(state: PlayerUiState, onSeek: (Long) -> Unit) {
    val duration = state.track?.durationMs ?: 0L
    // Keyed by song: a drag left over from the last song must not seek the next one.
    var dragging by remember(state.track?.uri) { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: state.progress
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Slider(
            value = fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { onSeek((it * duration).toLong()) }
                dragging = null
            },
            enabled = state.playback.restrictions.canSeek && duration > 0,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.onSurface,
                activeTrackColor = MaterialTheme.colorScheme.onSurface,
                inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
            ),
            modifier = Modifier.testTag("seek_bar"),
        )
        Row(Modifier.fillMaxWidth()) {
            // While dragging, show the time the finger is on, not where playback still is.
            val elapsed = dragging?.let { (it * duration).toLong() } ?: state.positionMs
            Text(formatDuration(elapsed), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            Text(formatDuration(duration), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Controls(state: PlayerUiState, actions: PlayerActions, layout: com.spotineil.core.model.PlayerButtonLayout) {
    val r = state.playback.restrictions
    val active = MaterialTheme.colorScheme.primary
    val normal = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (com.spotineil.core.model.PlayerButtonKey.Shuffle !in layout.hidden) {
            IconButton(onClick = actions.onShuffle, enabled = r.canToggleShuffle) {
                Icon(Icons.Rounded.Shuffle, stringResource(R.string.player_shuffle), tint = if (state.playback.shuffle) active else normal)
            }
        }
        IconButton(onClick = actions.onPrevious, enabled = r.canSkipPrevious, modifier = Modifier.size(56.dp)) {
            Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.player_previous), Modifier.size(40.dp))
        }
        FilledIconButton(
            onClick = actions.onTogglePlay,
            modifier = Modifier.size(72.dp).testTag("full_play_pause"),
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface),
        ) {
            if (state.playback.isLoading) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(40.dp),
                )
            } else {
                Icon(
                    if (state.playback.isPlaying || state.playback.isBuffering) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    stringResource(if (state.playback.isPlaying || state.playback.isBuffering) R.string.player_pause else R.string.player_play),
                    Modifier.size(40.dp),
                )
            }
        }
        IconButton(onClick = actions.onNext, enabled = r.canSkipNext, modifier = Modifier.size(56.dp).testTag("next_button")) {
            Icon(Icons.Rounded.SkipNext, stringResource(R.string.player_next), Modifier.size(40.dp))
        }
        if (com.spotineil.core.model.PlayerButtonKey.Repeat !in layout.hidden) {
            IconButton(onClick = actions.onRepeat, enabled = r.canRepeat) {
                Icon(
                    if (state.playback.repeat == RepeatMode.One) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    stringResource(R.string.player_repeat),
                    tint = if (state.playback.repeat != RepeatMode.Off) active else normal,
                )
            }
        }
    }
}
