package com.spotineil.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.component.rememberDominantColor
import com.spotineil.core.designsystem.theme.LocalGlass
import com.spotineil.core.designsystem.theme.LocalReduceMotion
import com.spotineil.core.designsystem.theme.LocalTextScale
import com.spotineil.core.designsystem.theme.glassPanel
import com.spotineil.core.model.FloatRect
import com.spotineil.core.model.MiniPlayerDisplay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The mini player as a floating widget (Settings → Music Player Display). Collapsed it is a
 * round button with dancing equalizer bars; expanded it looks like the docked mini player.
 * Either form can be dragged anywhere on screen: a drag starts moving after the touch slop,
 * so a tap still collapses/expands (icon form) or opens the full player (bar form), and taps
 * on the buttons inside are left to those buttons. [onDrop] settles the resting rect (the
 * host keeps it clear of the Home microphone and remembers the spot); until the first drop,
 * the saved [savedFraction] — or the bottom-left corner — decides where it sits. A tap on the
 * expanded bar hands its drawn rect to [onOpenPlayer] (when set) so the host can open the
 * full player growing out of that exact spot.
 */
@Composable
fun FloatingMiniPlayer(
    state: PlayerUiState,
    actions: PlayerActions,
    mode: MiniPlayerDisplay,
    artworkModifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
    bottomReserve: Dp = 88.dp,
    savedFraction: Pair<Float, Float>?,
    onDrop: (rect: FloatRect, maxX: Float, maxY: Float) -> FloatRect,
    onRectChanged: (FloatRect) -> Unit,
    onHidden: () -> Unit,
    onOpenPlayer: ((FloatRect) -> Unit)? = null,
) {
    val track = state.track ?: return
    DisposableEffect(Unit) { onDispose { onHidden() } }
    val currentOnOpen by rememberUpdatedState(onOpenPlayer)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val iconSize = 56.dp
        val barHeight = 60.dp * LocalTextScale.current.coerceIn(1f, 1.6f)
        val barWidth = (maxWidth - 24.dp).coerceAtLeast(120.dp)
        var collapsed by rememberSaveable { mutableStateOf(mode != MiniPlayerDisplay.FloatingBar) }
        val expanded = mode == MiniPlayerDisplay.FloatingBar || !collapsed
        val widgetW = if (expanded) barWidth else iconSize
        val widgetH = if (expanded) barHeight else iconSize
        val maxX = with(density) { (maxWidth - widgetW).coerceAtLeast(0.dp).toPx() }
        val maxY = with(density) { (maxHeight - bottomReserve - widgetH).coerceAtLeast(0.dp).toPx() }
        val widgetWPx = with(density) { widgetW.toPx() }
        val widgetHPx = with(density) { widgetH.toPx() }
        val marginPx = with(density) { 16.dp.toPx() }

        // Null until the person drags it: the shown spot follows the saved fraction, else the
        // default corner. A drag writes the real position here. [targetX]/[targetY] is where
        // the widget should rest; the displayed spot springs to it on drop (and when expanding
        // near an edge pushes it back on screen), but follows the finger exactly while dragging.
        var draggedPos by androidx.compose.runtime.remember { mutableStateOf<Offset?>(null) }
        val defaultX = savedFraction?.let { (it.first.coerceIn(0f, 1f) * maxX).coerceIn(0f, maxX) }
            ?: marginPx.coerceIn(0f, maxX)
        val defaultY = savedFraction?.let { (it.second.coerceIn(0f, 1f) * maxY).coerceIn(0f, maxY) }
            ?: (maxY - marginPx).coerceAtLeast(0f)
        val targetX = draggedPos?.x?.coerceIn(0f, maxX) ?: defaultX
        val targetY = draggedPos?.y?.coerceIn(0f, maxY) ?: defaultY

        var pressed by remember { mutableStateOf(false) }
        var dragging by remember { mutableStateOf(false) }
        val settleSpec = spring<Float>(dampingRatio = 0.82f, stiffness = 420f)
        val animX = remember { Animatable(0f) }
        val animY = remember { Animatable(0f) }
        var animInit by remember { mutableStateOf(false) }
        LaunchedEffect(targetX, targetY, dragging) {
            if (!animInit || dragging) {
                animX.snapTo(targetX)
                animY.snapTo(targetY)
                animInit = true
            } else {
                kotlinx.coroutines.coroutineScope {
                    launch { animX.animateTo(targetX, settleSpec) }
                    launch { animY.animateTo(targetY, settleSpec) }
                }
            }
        }
        val posX = animX.value.coerceIn(0f, maxX)
        val posY = animY.value.coerceIn(0f, maxY)

        // Press dips a little; dragging lifts a little.
        val scaleTarget = when {
            dragging -> 1.05f
            pressed -> 0.97f
            else -> 1f
        }
        val reduceMotion = LocalReduceMotion.current
        val scale by animateFloatAsState(
            if (reduceMotion) 1f else scaleTarget,
            if (reduceMotion) snap() else spring(dampingRatio = 0.7f, stiffness = 380f),
            label = "floatScale",
        )
        // Expanding/collapsing animates the widget's own size with a soft spring.
        val animW by animateDpAsState(widgetW, spring(dampingRatio = 0.85f, stiffness = 320f), label = "floatW")
        val animH by animateDpAsState(widgetH, spring(dampingRatio = 0.85f, stiffness = 320f), label = "floatH")
        val shadowElevation by animateDpAsState(
            if (dragging) 18.dp else 8.dp,
            spring(dampingRatio = 0.8f, stiffness = 380f),
            label = "floatShadow",
        )

        LaunchedEffect(targetX, targetY, widgetWPx, widgetHPx) {
            onRectChanged(FloatRect(targetX, targetY, widgetWPx, widgetHPx))
        }

        Box(
            Modifier
                .offset { IntOffset(posX.roundToInt(), posY.roundToInt()) }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .size(animW, animH)
                .pointerInput(expanded, maxX, maxY, widgetWPx, widgetHPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        pressed = true
                        // From where it is drawn now: this block is not restarted when the spot
                        // changes, so targetX/targetY here would still be the first drag's start.
                        val start = Offset(animX.value.coerceIn(0f, maxX), animY.value.coerceIn(0f, maxY))
                        var cur = start
                        var upChange: PointerInputChange? = null
                        var moved = Offset.Zero
                        var wasDragging = false
                        // Watch the rest of the press in the Initial pass and decide the tap
                        // there: this widget floats above the screen content, and a tap it does
                        // not consume is taken by whatever is underneath (a Home tile opened
                        // instead of the icon expanding). Consuming the up here, before the
                        // content sees it in the Main pass, keeps the tap on the widget —
                        // except over the bar's own buttons.
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial)
                                .changes.firstOrNull { it.id == down.id } ?: continue
                            if (!change.pressed) {
                                upChange = change
                                break
                            }
                            moved += change.positionChange()
                            if (moved.getDistance() > viewConfiguration.touchSlop) {
                                wasDragging = true
                                break
                            }
                        }
                        if (upChange != null) {
                            pressed = false
                            // The bar's buttons live at its right end (Like, Pause, Collapse);
                            // taps there are left to those buttons. Everywhere else — the whole
                            // icon, and the bar's artwork/title — is this widget's tap.
                            val buttonsDp = if (expanded) {
                                48f * (1 + (if (state.canLike) 1 else 0) +
                                    (if (mode == MiniPlayerDisplay.FloatingIcon) 1 else 0)) + 16f
                            } else {
                                0f
                            }
                            val buttonZoneStart = widgetWPx - with(density) { buttonsDp.dp.toPx() }
                            if (upChange.position.x < buttonZoneStart) {
                                upChange.consume()
                                // Expand the icon, or open the full player from the bar —
                                // handing over where the bar is drawn now ([cur] never moved
                                // on a clean tap) so the player grows out of that spot.
                                if (expanded) {
                                    val open = currentOnOpen
                                    if (open != null) {
                                        open(FloatRect(cur.x, cur.y, widgetWPx, widgetHPx))
                                    } else {
                                        actions.onExpand()
                                    }
                                } else {
                                    collapsed = false
                                }
                            }
                            return@awaitEachGesture
                        }
                        // A drag: carry on in the Main pass from where the Initial pass left off.
                        dragging = true
                        cur = Offset(
                            x = (start.x + moved.x).coerceIn(0f, maxX),
                            y = (start.y + moved.y).coerceIn(0f, maxY),
                        )
                        draggedPos = cur
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val delta = change.positionChange()
                            change.consume()
                            cur = Offset(
                                x = (cur.x + delta.x).coerceIn(0f, maxX),
                                y = (cur.y + delta.y).coerceIn(0f, maxY),
                            )
                            draggedPos = cur
                        }
                        pressed = false
                        // Hand the resting spot to the settle animation (dragging off first,
                        // so it springs there — mic step-aside included — instead of snapping).
                        dragging = false
                        val resolved = onDrop(FloatRect(cur.x, cur.y, widgetWPx, widgetHPx), maxX, maxY)
                        draggedPos = Offset(resolved.left, resolved.top)
                    }
                }
                .testTag("floating_player"),
        ) {
            if (expanded) {
                FloatingPlayerBar(
                    state = state,
                    actions = actions,
                    artworkModifier = artworkModifier,
                    titleModifier = titleModifier,
                    showCollapse = mode == MiniPlayerDisplay.FloatingIcon,
                    onCollapse = { collapsed = true },
                    dragging = dragging,
                )
            } else {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    shadowElevation = shadowElevation,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EqualizerBars(playing = state.playback.isPlaying || state.playback.isBuffering)
                    }
                }
            }
        }
    }
}

/** The expanded floating form: the docked mini player's looks, without its tap handling. */
@Composable
private fun FloatingPlayerBar(
    state: PlayerUiState,
    actions: PlayerActions,
    artworkModifier: Modifier,
    titleModifier: Modifier,
    showCollapse: Boolean,
    onCollapse: () -> Unit,
    dragging: Boolean,
) {
    val track = state.track ?: return
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val dominant by rememberDominantColor(track.imageUrl, surface)
    // over artwork, always light
    val tint = lerp(dominant.copy(alpha = 1f), Color.Black, 0.45f)
    val glass = LocalGlass.current
    val shape = RoundedCornerShape(16.dp)
    // The shadow deepens while the bar is being carried, then settles back down.
    val density = LocalDensity.current
    val elevation by animateDpAsState(
        if (dragging) 16.dp else 8.dp,
        spring(dampingRatio = 0.8f, stiffness = 380f),
        label = "barShadow",
    )
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                shadowElevation = with(density) { elevation.toPx() }
                this.shape = shape
                clip = false
            }
            .then(if (glass) Modifier.glassPanel(shape, fill = 0.14f, scrim = 0.94f) else Modifier.clip(shape).background(tint)),
    ) {
        Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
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
            if (showCollapse) {
                IconButton(onClick = onCollapse, modifier = Modifier.testTag("floating_collapse")) {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        stringResource(R.string.player_collapse),
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(24.dp),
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

/** Four equalizer bars dancing while music plays; still (mid-height) while paused. */
@Composable
private fun EqualizerBars(playing: Boolean) {
    val color = MaterialTheme.colorScheme.onPrimary
    val reduceMotion = LocalReduceMotion.current
    var t = 0f
    if (!reduceMotion) {
        val transition = rememberInfiniteTransition(label = "floating_eq")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
            label = "eq_phase",
        )
        t = animated
    }
    Canvas(Modifier.size(26.dp)) {
        val bars = 4
        val gap = size.width * 0.14f
        val barW = (size.width - gap * (bars - 1)) / bars
        for (i in 0 until bars) {
            val frac = if (playing && !reduceMotion) {
                0.3f + 0.7f * abs(sin((t + i * 0.25f) * 2.0 * Math.PI)).toFloat()
            } else {
                0.55f
            }
            val h = size.height * frac
            drawRoundRect(
                color = color,
                topLeft = Offset(x = i * (barW + gap), y = (size.height - h) / 2f),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}
