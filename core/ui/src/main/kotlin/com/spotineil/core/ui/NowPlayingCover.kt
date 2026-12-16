package com.spotineil.core.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.spotineil.core.player.video.Bars
import com.spotineil.core.player.video.MusicVideoState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Remembers which way the last skip went (Next or Previous), so the cover slides the right way.
 * Screens that know the queue position pass it to [NowPlayingCover] as well; this hint wins.
 */
@Stable
class SkipDirection {
    private var hint: Boolean? = null
    private var hintAt = 0L

    fun next() = set(true)

    fun previous() = set(false)

    private fun set(forward: Boolean) {
        hint = forward
        hintAt = SystemClock.uptimeMillis()
    }

    /** Which way the song just changed: forward unless Previous was pressed or the position went back. */
    internal fun forward(fromIndex: Int?, toIndex: Int?): Boolean {
        val pressed = hint?.takeIf { SystemClock.uptimeMillis() - hintAt < HINT_MS }
        hint = null
        if (pressed != null) return pressed
        if (fromIndex != null && toIndex != null && fromIndex != toIndex) return toIndex > fromIndex
        return true
    }

    private companion object {
        // Previous within the first seconds of a song only restarts it: the hint then goes stale.
        const val HINT_MS = 4_000L
    }
}

@Composable
fun rememberSkipDirection(): SkipDirection = remember { SkipDirection() }

/**
 * The Now playing cover ([LivingCover]) that slides to the side when the song changes: the old
 * cover leaves one way while the new one comes in from the other, following Next or Previous.
 * Swiping the cover sideways skips too, and touching and holding it picks a [CoverStyleSheet].
 * Tapping it switches to the song's music video: the cover stays until the video is ready and then
 * fades into it, and the music just plays on. Tapping the video shows its controls (play or pause,
 * and full screen); "Song" at the top of the player brings the cover back.
 */
@Composable
fun NowPlayingCover(
    songKey: Any?,
    imageUrl: String?,
    contentDescription: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    index: Int? = null,
    direction: SkipDirection = rememberSkipDirection(),
    onSwipeNext: (() -> Unit)? = null,
    onSwipePrevious: (() -> Unit)? = null,
    /** The song, to find Apple Music motion artwork for its album (when turned on). */
    title: String? = null,
    artist: String? = null,
    album: String? = null,
    /** How far the music video may go past the cover on each side (up to the edges of the screen). */
    videoOverhang: Dp = 0.dp,
    /**
     * Called on a double-tap on the cover, true when the tap landed on the right side.
     * Null (the default) keeps single taps instant; setting it makes the cover wait briefly
     * to tell a double-tap from a single one.
     */
    onCoverDoubleTap: ((Boolean) -> Unit)? = null,
    /** Which section the long-press sheet opens on. */
    coverSheetInitialSection: CoverSheetSection = CoverSheetSection.Style,
    /** Whether long-pressing the cover opens the style/visualizer sheet at all. */
    longPressOpensSheet: Boolean = true,
    /** Runs instead when the long-press is set to another action (Like, Next, Lyrics…). */
    onCoverLongPress: (() -> Unit)? = null,
    /**
     * Fill the whole box the caller gives: the video covers it edge to edge, centre-cropped,
     * instead of fitting inside with its own size. Immersive uses this so the video fills the
     * whole portrait screen behind the player.
     */
    fill: Boolean = false,
    /**
     * Told whether a music video is on screen, so a screen that puts a dark shade over the cover
     * (Immersive) can take the shade away while the video plays.
     */
    onVideoShowing: (Boolean) -> Unit = {},
    /**
     * Show the "No music video found" message over the cover when "Video" is chosen and there
     * is none. Defaults to [fill]; a screen that fits the video whole passes true itself.
     */
    showNoVideoMessage: Boolean = fill,
    /**
     * Immersive's tap on a playing video: called instead of toggling the small video controls.
     * Immersive hides the small controls (its player overlay already has play, full screen and
     * the rest) and uses this tap to hide or show the whole overlay. Null keeps the old behavior.
     */
    onVideoTap: (() -> Unit)? = null,
) {
    val video = rememberNowPlayingVideo()
    val toggleVideo by rememberUpdatedState(video?.toggle)
    val videoShowing = video?.showing == true
    val reportVideoShowing by rememberUpdatedState(onVideoShowing)
    SideEffect { reportVideoShowing(videoShowing) }
    val videoShowingNow by rememberUpdatedState(videoShowing)
    val videoBars = video?.player?.bars ?: Bars()
    val controls = rememberControlsState(isPlaying)
    LaunchedEffect(videoShowing) { if (!videoShowing) controls.hide() }
    val videoTap by rememberUpdatedState(onVideoTap)
    var fullScreen by remember { mutableStateOf(false) }
    val cutX = animateFloatAsState(videoBars.x, tween(500), label = "side bars")
    // Smaller bars mean a part of the picture is hidden: show it at once.
    val shownBars = remember { floatArrayOf(0f) }
    val cutY = animateFloatAsState(
        videoBars.y,
        if (videoBars.y < shownBars[0]) snap() else tween(300),
        label = "top bars",
    )
    SideEffect { shownBars[0] = videoBars.y }
    val videoAlpha by animateFloatAsState(if (videoShowing) 1f else 0f, tween(350), label = "music video")
    // Nobody sees the cover then: it stops moving, so the video has the phone to itself.
    val covered = videoAlpha == 1f
    val switchLabel = stringResource(if (videoShowing) R.string.ui_video_controls else R.string.ui_video_switch)
    val motion = rememberMotionArtwork(title, artist, album)
    val reducedMotion = rememberReducedMotion()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val swipeNext by rememberUpdatedState(onSwipeNext)
    val swipePrevious by rememberUpdatedState(onSwipePrevious)
    var pickStyle by remember { mutableStateOf(false) }
    val coverDoubleTap by rememberUpdatedState(onCoverDoubleTap)
    val coverLongPress by rememberUpdatedState(onCoverLongPress)
    // On the cover, and on the video too: it is wider than the cover.
    val taps = Modifier.pointerInput(onCoverDoubleTap != null, longPressOpensSheet) {
        detectTapGestures(
            onTap = {
                if (videoShowingNow) {
                    videoTap?.invoke() ?: controls.toggle()
                } else {
                    toggleVideo?.let { toggle ->
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        toggle()
                    }
                }
            },
            onDoubleTap = coverDoubleTap?.let { tap ->
                { offset: Offset -> tap(offset.x > size.width * 0.55f) }
            },
            onLongPress = {
                if (longPressOpensSheet) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    pickStyle = true
                } else {
                    coverLongPress?.let { action ->
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        action()
                    }
                }
            },
        )
    }

    var shownKey by remember { mutableStateOf(songKey) }
    var shownIndex by remember { mutableStateOf(index) }
    // The picture of the song on show, kept for when it has to slide away.
    val shown = remember { arrayOf(imageUrl, contentDescription) }
    SideEffect {
        if (songKey == shownKey) {
            shown[0] = imageUrl
            shown[1] = contentDescription
        }
    }
    var leaving by remember { mutableStateOf<Pair<String?, String?>?>(null) }
    var forward by remember { mutableStateOf(true) }
    var leavingFrom by remember { mutableFloatStateOf(0f) }
    val slide = remember { Animatable(1f) } // 0 → 1 while the new cover comes in
    val drag = remember { Animatable(0f) } // where the finger has moved the cover, in px
    var width by remember { mutableIntStateOf(0) }

    LaunchedEffect(songKey) {
        if (songKey == shownKey) return@LaunchedEffect
        if (reducedMotion) {
            shownKey = songKey
            shownIndex = index
            drag.snapTo(0f)
            return@LaunchedEffect
        }
        forward = direction.forward(shownIndex, index)
        leavingFrom = drag.value
        leaving = shown[0] to shown[1]
        drag.snapTo(0f)
        slide.snapTo(0f)
        shownKey = songKey
        shownIndex = index
        try {
            slide.animateTo(1f, tween(SLIDE_MS, easing = FastOutSlowInEasing))
        } finally {
            leaving = null
        }
    }

    // Between the song changing and the slide starting (one frame): the old cover, where it was.
    val pending = songKey != shownKey && !reducedMotion
    val outgoing = if (pending) shown[0] to shown[1] else leaving

    Box(
        modifier
            .onSizeChanged { width = it.width }
            .then(
                if (video == null) Modifier else Modifier.semantics {
                    onClick(switchLabel) {
                        if (videoShowingNow) {
                            videoTap?.invoke() ?: controls.toggle()
                        } else {
                            toggleVideo?.invoke()
                        }
                        true
                    }
                },
            )
            .then(taps)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        val d = drag.value
                        val goNext = swipeNext
                        val goPrevious = swipePrevious
                        val keyAtSwipe = shownKey
                        val action = when {
                            d < -width * SWIPE_FRACTION && goNext != null -> { direction.next(); goNext }
                            d > width * SWIPE_FRACTION && goPrevious != null -> { direction.previous(); goPrevious }
                            else -> null
                        }
                        scope.launch {
                            if (action == null) {
                                drag.animateTo(0f, spring(Spring.DampingRatioMediumBouncy))
                                return@launch
                            }
                            action()
                            // Keep it moving out while the next song loads; back if the song stays (Previous restarts it).
                            launch { drag.animateTo(if (d < 0) -width * 0.6f else width * 0.6f, tween(250)) }
                            delay(SWIPE_WAIT_MS)
                            if (shownKey == keyAtSwipe) drag.animateTo(0f, spring(Spring.DampingRatioMediumBouncy))
                        }
                    },
                    onDragCancel = { scope.launch { drag.animateTo(0f) } },
                ) { change, amount ->
                    change.consume()
                    val towardNext = drag.value + amount < 0
                    val allowed = if (towardNext) swipeNext != null else swipePrevious != null
                    scope.launch { drag.snapTo(drag.value + amount * if (allowed) 1f else 0.25f) }
                }
            },
    ) {
        outgoing?.let { (url, description) ->
            LivingCover(
                url,
                description,
                isPlaying = false,
                shape = shape,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val p = if (pending) 0f else slide.value
                        val from = if (pending) drag.value else leavingFrom
                        val to = (if (forward) -1f else 1f) * width * 1.15f
                        translationX = from + (to - from) * p
                        alpha = 1f - 0.6f * p
                        val s = 1f - 0.12f * p
                        scaleX = s
                        scaleY = s
                    },
            )
        }
        LivingCover(
            imageUrl,
            contentDescription,
            isPlaying = isPlaying && !covered,
            shape = shape,
            motionUrl = motion.takeUnless { pending || covered },
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    if (pending) {
                        alpha = 0f
                        return@graphicsLayer
                    }
                    alpha = 1f - videoAlpha
                    val p = slide.value
                    translationX = if (p < 1f) (if (forward) 1f else -1f) * width * 1.15f * (1f - p) else drag.value
                    val s = 0.88f + 0.12f * p
                    scaleX = s
                    scaleY = s
                },
        )
        video?.takeIf { it.ready != null && !pending }?.let { shown ->
            Box(
                Modifier
                    .align(Alignment.Center)
                    .videoSize(if (fill) 0.dp else videoOverhang, fill) { shown.player.ratio * (1f - 2 * cutX.value) / (1f - 2 * cutY.value) }
                    .graphicsLayer {
                        alpha = videoAlpha
                        translationX = drag.value
                    }
                    // Up to the edges of the screen, rounded corners would look cut off.
                    .clip(if (fill || videoOverhang > 0.dp) RectangleShape else shape)
                    .then(if (videoShowing) taps else Modifier)
                    .testTag("music_video"),
            ) {
                MusicVideoPicture(shown.player, Modifier.matchParentSize(), cutX = { cutX.value }, cutY = { cutY.value })
                if (onVideoTap == null) {
                    SmallVideoControls(
                        visible = controls.visible,
                        isPlaying = isPlaying,
                        onPlayPause = { shown.playPause(); controls.show() },
                        onFullScreen = { controls.hide(); fullScreen = true },
                    )
                }
            }
        }
        // Fill (Immersive) with "Video" chosen but no usable music video: say so over the
        // artwork instead of showing some other video (a lyric or audio video) or nothing at all.
        if (showNoVideoMessage && video != null && video.wanted && video.ready == null) {
            val message = when (video.state) {
                MusicVideoState.NotFound -> stringResource(R.string.ui_video_none)
                MusicVideoState.OutOfStep -> stringResource(R.string.ui_video_out_of_step)
                else -> null
            }
            if (message != null) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("no_music_video"),
                ) {
                    Text(message, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    if (fullScreen && video != null) {
        FullScreenVideo(
            imageUrl = imageUrl,
            hasVideo = video.ready != null,
            onNext = onSwipeNext?.let { next -> { direction.next(); next() } },
            onPrevious = onSwipePrevious?.let { previous -> { direction.previous(); previous() } },
            onClose = { fullScreen = false },
        )
    }

    if (pickStyle) CoverStyleSheet(
        previewImageUrl = imageUrl,
        onDismiss = { pickStyle = false },
        initialSection = coverSheetInitialSection,
    )
}

private const val SLIDE_MS = 420
private const val SWIPE_FRACTION = 0.22f
private const val SWIPE_WAIT_MS = 1_500L
