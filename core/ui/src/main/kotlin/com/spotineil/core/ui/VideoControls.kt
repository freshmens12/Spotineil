package com.spotineil.core.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.TextureView
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.component.formatDuration
import com.spotineil.core.model.PlaybackState
import com.spotineil.core.player.video.SongClock
import kotlinx.coroutines.delay

/**
 * The picture of the music video (see [MusicVideoPlayer]), with [cutX] and [cutY] of its bars cut off.
 * With [mirror] the view is fed by the player's second, smallest-size player, so the same video
 * can play in two places at full frame rate (one decoder cannot feed two views: they would steal
 * each other's frames). The small left square in Immersive landscape uses it; the full-screen
 * landscape background and every portrait video use the main player (its best size, so the big
 * picture stays sharp).
 */
@Composable
internal fun MusicVideoPicture(
    player: MusicVideoPlayer,
    modifier: Modifier,
    cutX: () -> Float,
    cutY: () -> Float,
    mirror: Boolean = false,
) {
    AndroidView(
        factory = { TextureView(it).also { view -> if (mirror) player.showMirror(view) else player.show(view) } },
        modifier = modifier.withoutBars(cutX, cutY),
        update = { it.keepScreenOn = player.watching },
        onRelease = { view -> if (mirror) player.hideMirror(view) else player.hide(view) },
    )
}

/** Controls that go away by themselves while the music plays. */
internal class ControlsState {
    var visible by mutableStateOf(false)
        private set

    /** Changes with every touch, so the time until they go away starts again. */
    var touched by mutableIntStateOf(0)
        private set

    fun toggle() = if (visible) hide() else show()

    fun show() {
        visible = true
        touched++
    }

    fun hide() {
        visible = false
    }
}

@Composable
internal fun rememberControlsState(isPlaying: Boolean): ControlsState {
    val state = remember { ControlsState() }
    LaunchedEffect(state.visible, state.touched, isPlaying) {
        if (state.visible && isPlaying) {
            delay(HIDE_AFTER_MS)
            state.hide()
        }
    }
    return state
}

/** Over the small video: play or pause, and full screen. */
@Composable
internal fun BoxScope.SmallVideoControls(visible: Boolean, isPlaying: Boolean, onPlayPause: () -> Unit, onFullScreen: () -> Unit) {
    AnimatedVisibility(visible, Modifier.matchParentSize(), enter = fadeIn(tween(150)), exit = fadeOut(tween(250))) {
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).testTag("video_controls")) {
                PlayPauseButton(isPlaying, onPlayPause, 56.dp, Modifier.align(Alignment.Center))
                ControlButton(
                    Icons.Rounded.Fullscreen,
                    stringResource(R.string.ui_video_full_screen),
                    onFullScreen,
                    Modifier.align(Alignment.BottomEnd).padding(4.dp).testTag("video_full_screen"),
                )
            }
        }
    }
}

/**
 * The music video on the whole screen, turned sideways. The music and the video just go on. When the
 * next song has no music video, its cover is shown here instead.
 */
@Composable
internal fun FullScreenVideo(
    imageUrl: String?,
    hasVideo: Boolean,
    onNext: (() -> Unit)?,
    onPrevious: (() -> Unit)?,
    onClose: () -> Unit,
    viewModel: MusicVideoViewModel = hiltViewModel(),
) {
    val state by viewModel.playback.state.collectAsStateWithLifecycle()
    FullScreenVideoFrame(
        imageUrl = imageUrl,
        hasVideo = hasVideo,
        player = viewModel.player,
        state = state,
        onNext = onNext,
        onPrevious = onPrevious,
        onPlayPause = viewModel.playback::togglePlayPause,
        onSeek = viewModel.playback::seekTo,
        onClose = onClose,
    )
}

/**
 * The full-screen music video with the given transport. A null [onPlayPause] or [onSeek]
 * shows that control disabled, so a Listen Party guest without control can watch along
 * without driving the room.
 */
@Composable
internal fun FullScreenVideoFrame(
    imageUrl: String?,
    hasVideo: Boolean,
    player: MusicVideoPlayer,
    state: PlaybackState,
    onNext: (() -> Unit)?,
    onPrevious: (() -> Unit)?,
    onPlayPause: (() -> Unit)?,
    onSeek: ((Long) -> Unit)?,
    onClose: () -> Unit,
) {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        val before = activity?.requestedOrientation
        // Either way round, also when turning the screen is locked.
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { if (before != null) activity.requestedOrientation = before }
    }
    // Opened while the phone was still upright, the window kept that size after turning until
    // something was touched. So it opens once the phone has turned (or after a moment, for a
    // phone that can't).
    val sideways = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var waited by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(TURN_WAIT_MS)
        waited = true
    }
    if (!sideways && !waited) return
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        WholeScreen()
        val controls = rememberControlsState(state.isPlaying)
        LaunchedEffect(Unit) { controls.show() }
        var fill by rememberSaveable { mutableStateOf(false) }
        val showLabel = stringResource(R.string.ui_video_controls)
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clipToBounds()
                .semantics { onClick(showLabel) { controls.toggle(); true } }
                .pointerInput(Unit) { detectTapGestures(onTap = { controls.toggle() }) }
                .testTag("full_screen_video"),
            contentAlignment = Alignment.Center,
        ) {
            val alpha by animateFloatAsState(if (hasVideo && player.showing) 1f else 0f, tween(350), label = "full screen video")
            // Here the picture's size depends on its bars, so only those that are always there go:
            // it must not grow and shrink from scene to scene.
            val cutX = animateFloatAsState(player.steadyBars.x, tween(500), label = "side bars")
            val cutY = animateFloatAsState(player.steadyBars.y, tween(500), label = "top bars")
            if (alpha < 1f) CoverImage(imageUrl, null, Modifier.size(220.dp).graphicsLayer { this.alpha = 1f - alpha }, shape = MaterialTheme.shapes.medium)
            if (hasVideo) {
                MusicVideoPicture(
                    player,
                    Modifier
                        .videoSize(0.dp, fill) { player.ratio * (1f - 2 * cutX.value) / (1f - 2 * cutY.value) }
                        .graphicsLayer { this.alpha = alpha }
                        .clipToBounds()
                        .testTag("music_video_full"),
                    cutX = { cutX.value },
                    cutY = { cutY.value },
                )
            }
            AnimatedVisibility(controls.visible, Modifier.fillMaxSize(), enter = fadeIn(tween(150)), exit = fadeOut(tween(250))) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).safeDrawingPadding().testTag("full_screen_controls")) {
                        Row(
                            Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ControlButton(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.ui_video_exit_full_screen), onClose)
                            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                Text(
                                    state.track?.name.orEmpty(),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    state.track?.artists.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (hasVideo) {
                                ControlButton(
                                    if (fill) Icons.Rounded.FitScreen else Icons.Rounded.CropFree,
                                    stringResource(if (fill) R.string.ui_video_fit else R.string.ui_video_fill),
                                    { fill = !fill; controls.show() },
                                    Modifier.testTag("video_fill"),
                                )
                            }
                        }
                        Row(
                            Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(32.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ControlButton(
                                Icons.Rounded.SkipPrevious, stringResource(R.string.ui_video_previous),
                                { onPrevious?.invoke(); controls.show() }, enabled = onPrevious != null, size = 56.dp,
                            )
                            PlayPauseButton(
                                state.isPlaying,
                                { onPlayPause?.invoke(); controls.show() },
                                72.dp,
                                enabled = onPlayPause != null,
                            )
                            ControlButton(
                                Icons.Rounded.SkipNext, stringResource(R.string.ui_video_next),
                                { onNext?.invoke(); controls.show() }, enabled = onNext != null, size = 56.dp,
                            )
                        }
                        Row(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Timeline(
                                songKey = state.track?.uri,
                                durationMs = state.track?.durationMs ?: 0L,
                                onTouch = controls::show,
                                onSeek = onSeek,
                                modifier = Modifier.weight(1f),
                            )
                            ControlButton(
                                Icons.Rounded.FullscreenExit, stringResource(R.string.ui_video_exit_full_screen), onClose,
                                Modifier.testTag("video_exit_full_screen"),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Timeline(songKey: Any?, durationMs: Long, onTouch: () -> Unit, onSeek: ((Long) -> Unit)?, modifier: Modifier) {
    var position by remember(songKey) { mutableLongStateOf(0L) }
    // Where the finger is, and then where the song is going, until it has got there.
    var dragged by remember(songKey) { mutableFloatStateOf(-1f) }
    var dragging by remember(songKey) { mutableStateOf(false) }
    LaunchedEffect(songKey) {
        while (true) {
            SongClock.now()?.let { position = it.positionMs }
            delay(250)
        }
    }
    LaunchedEffect(dragging, songKey) {
        if (!dragging && dragged >= 0f) {
            delay(700)
            dragged = -1f
        }
    }
    val length = durationMs.coerceAtLeast(1L).toFloat()
    val shown = if (dragged >= 0f) dragged else position.toFloat().coerceIn(0f, length)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(formatDuration(shown.toLong()), style = MaterialTheme.typography.labelMedium)
        Slider(
            value = shown,
            onValueChange = {
                if (onSeek != null) {
                    dragging = true
                    dragged = it
                    onTouch()
                }
            },
            onValueChangeFinished = {
                if (onSeek != null) {
                    if (dragged >= 0f) onSeek(dragged.toLong())
                    dragging = false
                }
                onTouch()
            },
            enabled = onSeek != null && durationMs > 0,
            valueRange = 0f..length,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.3f),
            ),
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp).testTag("video_timeline"),
        )
        Text(formatDuration(durationMs), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun PlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    size: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) = ControlButton(
    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
    stringResource(if (isPlaying) R.string.ui_video_pause else R.string.ui_video_play),
    onClick,
    modifier.testTag("video_play_pause"),
    enabled = enabled,
    size = size,
)

@Composable
private fun ControlButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 48.dp,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = 0.35f)),
        modifier = modifier.size(size),
    ) { Icon(icon, label, Modifier.size(size * 0.62f)) }
}

/** Uses the whole screen for this dialog, also under the camera hole, without the system's bars. */
@Composable
internal fun WholeScreen() {
    val view = LocalView.current
    // Turning the phone later must not leave it at the old size until something is touched.
    val configuration = LocalConfiguration.current
    LaunchedEffect(configuration.orientation, configuration.screenWidthDp, configuration.screenHeightDp) {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
        repeat(3) {
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.decorView.requestLayout()
            view.requestLayout()
            delay(250)
        }
    }
    DisposableEffect(view) {
        (view.parent as? DialogWindowProvider)?.window?.let { window ->
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            window.setDimAmount(0f)
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            WindowCompat.getInsetsController(window, view).apply {
                // A swipe from the edge shows them for a moment.
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val HIDE_AFTER_MS = 3_500L
private const val TURN_WAIT_MS = 1_000L
