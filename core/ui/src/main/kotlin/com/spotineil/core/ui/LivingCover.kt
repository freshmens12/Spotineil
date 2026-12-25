package com.spotineil.core.ui

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.component.rememberDominantColor
import com.spotineil.core.designsystem.theme.LocalReduceMotion
import com.spotineil.core.model.CoverStyle
import com.spotineil.core.model.VisualizerStyle
import com.spotineil.core.player.AudioLevel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Settings → Appearance → Cover style. Provided by the app. */
val LocalCoverStyle = staticCompositionLocalOf { CoverStyle.Living }

/** Whether the cover visualizer is enabled. */
val LocalVisualizerEnabled = staticCompositionLocalOf { false }

/** What the cover visualizer shows (Settings → Appearance → Cover visualizer). */
val LocalVisualizerStyle = staticCompositionLocalOf { VisualizerStyle.All }

/** True when Reduce motion is on in Settings or the phone's "Remove animations" is on: covers then stay still. */
@Composable
internal fun rememberReducedMotion(): Boolean {
    if (LocalReduceMotion.current) return true
    val context = LocalContext.current
    return remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            .getOrDefault(false)
    }
}

/**
 * The cover on the Now playing screen, brought to life in the chosen [CoverStyle] while the song
 * plays: it follows how loud the music is right now (see [AudioLevel]) and rests when paused.
 * [CoverStyle.Still] keeps the picture still but still shows the visualizer, if it is on; the
 * phone's "Remove animations" turns both off.
 */
@Composable
fun LivingCover(
    imageUrl: String?,
    contentDescription: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    style: CoverStyle = LocalCoverStyle.current,
    /** Apple Music motion artwork for this song (see [rememberMotionArtwork]), played over the picture. */
    motionUrl: String? = null,
    /** Show the audio-reactive visualizer over the cover. */
    visualizer: Boolean = LocalVisualizerEnabled.current,
    /** What that visualizer draws. */
    visualizerStyle: VisualizerStyle = LocalVisualizerStyle.current,
    /**
     * Draw the visualizer in the Immersive style too. Immersive keeps it off in portrait, but
     * the landscape full-screen lyrics show the chosen visualizer on the left-hand cover.
     */
    visualizerInImmersive: Boolean = false,
) {
    val reducedMotion = rememberReducedMotion()
    // Immersive fills the whole top of Now playing: the picture changes the layout there, so it
    // stays still and carries no visualizer (the choice is kept for the other styles).
    val stillCover = style == CoverStyle.Still || style == CoverStyle.Immersive || reducedMotion
    // The visualizer moves, so a Still cover draws it too; only "Remove animations" keeps it off.
    val showVisualizer = visualizer && isPlaying && !reducedMotion &&
        (style != CoverStyle.Immersive || visualizerInImmersive)
    if (stillCover && !showVisualizer) {
        CoverArt(imageUrl, contentDescription, modifier, shape, motionUrl.takeUnless { reducedMotion }, isPlaying)
        return
    }
    val art: CoverArtSlot = { m, s -> CoverArt(imageUrl, contentDescription, m, s, motionUrl, isPlaying) }
    val glow by rememberDominantColor(imageUrl, Color.Transparent)
    val motion = rememberCoverMotion(
        isPlaying,
        spinDegreesPerSecond = when (style) {
            CoverStyle.Vinyl -> 200f // 33⅓ rpm, like a real record
            CoverStyle.Disc -> 72f
            CoverStyle.Cassette -> 150f
            else -> 0f
        },
    )
    if (stillCover) {
        // A flat picture, with only the visualizer moving over it.
        Box(modifier) {
            CoverArt(imageUrl, contentDescription, Modifier.fillMaxSize(), shape, null, isPlaying)
            CoverVisualizer(glow = glow, motion = motion, shape = shape, style = visualizerStyle)
        }
        return
    }
    // Only the wrapper carries the caller's modifier. Handing the same one to the cover inside
    // would apply its transform twice, which doubled the Now Playing song-change slide.
    Box(modifier) {
        val inner = Modifier.fillMaxSize()
        when (style) {
            CoverStyle.Vinyl -> VinylCover(art, isPlaying, motion, glow, inner)
            CoverStyle.Disc -> DiscCover(art, motion, glow, inner)
            CoverStyle.Beat -> BeatCover(art, motion, glow, inner, shape)
            CoverStyle.Tilt -> TiltCover(art, motion, inner, shape)
            CoverStyle.Ripples -> RippleCover(art, motion, glow, inner, shape)
            // A moving cover would be stretched on the wide label: the picture only.
            CoverStyle.Cassette -> CassetteCover({ m, s -> CoverArt(imageUrl, contentDescription, m, s, null, isPlaying) }, motion, glow, inner)
            CoverStyle.Neon -> NeonCover(art, motion, glow, inner, shape)
            // Unreachable (Immersive returns as still above); kept so the list stays complete.
            CoverStyle.Immersive -> DriftCover(art, motion, glow, inner, shape)
            CoverStyle.Living, CoverStyle.Still -> DriftCover(art, motion, glow, inner, shape)
        }
        // In front of the cover, so it is actually seen: light waves over the artwork, cut to the
        // same outline so they read as part of it rather than as a patch on top.
        if (visualizer && isPlaying) {
            CoverVisualizer(
                glow = glow,
                motion = motion,
                shape = if (style == CoverStyle.Vinyl || style == CoverStyle.Disc) CircleShape else shape,
                style = visualizerStyle,
            )
        }
    }
}

// ---- The music, turned into motion ----

/** Time, loudness, beats and spin shared by the styles. Only changes while something moves. */
@Stable
internal class CoverMotion {
    /** Seconds of playing (stands still while paused). */
    var seconds by mutableFloatStateOf(0f)

    /** How strongly the music hits right now, 0..1. */
    var pulse by mutableFloatStateOf(0f)

    /** 1 right on a beat, fading to 0 shortly after. */
    var beat by mutableFloatStateOf(0f)

    /** How many beats so far (each one flips the Beat style's wobble). */
    var beats by mutableIntStateOf(0)

    /** Turn of a record or CD, in degrees. Speeds up and slows down smoothly, like a turntable. */
    var spin by mutableFloatStateOf(0f)

    /** Keeps running after a pause, so rings already on their way fade out. */
    var ringClock by mutableFloatStateOf(0f)

    /** When the last few rings started (on [ringClock]), for the Ripples style. */
    val rings = FloatArray(RINGS) { -100f }
    var ringCount by mutableIntStateOf(0)

    internal var spinSpeed = 0f
    internal var lastBeatAt = -10f
    internal var lastRingAt = -10f

    fun addRing() {
        rings[ringCount % RINGS] = ringClock
        lastRingAt = ringClock
        ringCount++
    }

    companion object {
        const val RINGS = 6
    }
}

@Composable
internal fun rememberCoverMotion(isPlaying: Boolean, spinDegreesPerSecond: Float): CoverMotion {
    val m = remember { CoverMotion() }
    LaunchedEffect(isPlaying, spinDegreesPerSecond) {
        var last = 0L
        var fast = 0f
        var slow = 0f
        var armed = true
        while (true) {
            withFrameNanos { frame ->
                val dt = if (last == 0L) 0f else ((frame - last) / 1e9f).coerceAtMost(0.1f)
                last = frame
                m.ringClock += dt
                if (isPlaying) {
                    m.seconds += dt
                    val level = AudioLevel.at()
                    // Quick to rise, slower to fall; the difference from the longer average is the beat.
                    fast += (level - fast) * (if (level > fast) 0.45f else 0.12f)
                    slow += (level - slow) * 0.02f
                    val onset = fast - slow
                    m.pulse = (onset * 2.5f + fast * 0.25f).coerceIn(0f, 1f)
                    if (armed && onset > 0.09f && m.ringClock - m.lastBeatAt > 0.28f) {
                        armed = false
                        m.lastBeatAt = m.ringClock
                        m.beat = 1f
                        m.beats++
                        m.addRing()
                    } else if (onset < 0.04f) {
                        armed = true
                    }
                    // Quiet songs still get a ring now and then.
                    if (m.ringClock - m.lastRingAt > 3f) m.addRing()
                } else {
                    m.pulse *= 0.9f
                }
                m.beat *= exp(-dt * 5f)
                // A turntable takes a moment to get up to speed, and to come to rest.
                val target = if (isPlaying) spinDegreesPerSecond else 0f
                m.spinSpeed += (target - m.spinSpeed) * min(1f, dt * if (isPlaying) 1.8f else 1.4f)
                if (m.spinSpeed < 0.3f && !isPlaying) m.spinSpeed = 0f
                m.spin = (m.spin + m.spinSpeed * dt) % 360f
            }
            val ringsDone = m.ringClock - m.lastRingAt > RING_SECONDS
            if (!isPlaying && m.pulse < 0.001f && m.beat < 0.001f && m.spinSpeed == 0f && ringsDone) break
        }
    }
    return m
}

/** A soft glow in the cover's own colours behind it, breathing with the music. */
private fun Modifier.coverGlow(color: Color, strength: () -> Float): Modifier = drawBehind {
    if (color.alpha == 0f) return@drawBehind
    val s = strength()
    val radius = size.minDimension * (0.66f + 0.1f * s)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(color.copy(alpha = (0.32f + 0.45f * s) * color.alpha), Color.Transparent),
            center = Offset(size.width / 2, size.height / 2),
            radius = radius,
        ),
        radius = radius,
    )
}

// ---- Living: slow zoom and drift, pulse and glow ----

@Composable
private fun DriftCover(art: CoverArtSlot, m: CoverMotion, glow: Color, modifier: Modifier, shape: Shape) {
    Box(modifier.coverGlow(glow) { m.pulse }) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    val s = 1f + 0.03f * m.pulse
                    scaleX = s
                    scaleY = s
                }
                .clip(shape),
        ) {
            art(Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        // Slow zoom and drift; always zoomed in enough that the edges never show.
                        val t = m.seconds
                        val zoom = 1.09f + 0.04f * sin(t * TAU / 23f)
                        scaleX = zoom
                        scaleY = zoom
                        translationX = size.width * 0.022f * sin(t * TAU / 31f)
                        translationY = size.height * 0.022f * cos(t * TAU / 37f)
                    }, RectangleShape
            )
        }
    }
}

// ---- Vinyl: a spinning record with the cover as its label, and a tonearm ----

@Composable
private fun VinylCover(art: CoverArtSlot, isPlaying: Boolean, m: CoverMotion, glow: Color, modifier: Modifier) {
    // The arm swings onto the record when the song plays and lifts off when paused.
    val arm by animateFloatAsState(if (isPlaying) ARM_ON_RECORD else ARM_AT_REST, tween(800, easing = FastOutSlowInEasing), label = "tonearm")
    Box(modifier.coverGlow(glow) { m.pulse }) {
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxSize(0.94f)
                .graphicsLayer {
                    val s = 1f + 0.012f * m.pulse
                    scaleX = s
                    scaleY = s
                },
        ) {
            Canvas(Modifier.matchParentSize()) { drawRecord() }
            art(Modifier
                    .align(Alignment.Center)
                    .fillMaxSize(LABEL_FRACTION)
                    .graphicsLayer { rotationZ = m.spin }
                    .clip(CircleShape), CircleShape
            )
            Canvas(Modifier.matchParentSize()) { drawSpindle() }
        }
        Canvas(Modifier.matchParentSize()) { drawTonearm(arm) }
    }
}

private fun DrawScope.drawRecord() {
    val r = size.minDimension / 2
    val c = center
    drawCircle(Brush.radialGradient(listOf(Color(0xFF262626), Color(0xFF0D0D0D)), c, r), r, c)
    // Grooves: fine rings, a little brighter every few, and the quiet gaps between tracks.
    var groove = r * (LABEL_FRACTION + 0.02f)
    var i = 0
    while (groove < r * 0.97f) {
        drawCircle(Color.White.copy(alpha = if (i % 6 == 0) 0.075f else 0.035f), groove, c, style = Stroke(1f))
        groove += r * 0.017f
        i++
    }
    for (gap in floatArrayOf(0.6f, 0.73f, 0.86f)) {
        drawCircle(Color.Black.copy(alpha = 0.45f), r * gap, c, style = Stroke(r * 0.012f))
    }
    // Light catching the grooves. It stays put while the record turns, as on a real turntable.
    drawCircle(
        Brush.sweepGradient(
            0f to Color.Transparent,
            0.08f to Color.White.copy(alpha = 0.12f),
            0.17f to Color.Transparent,
            0.55f to Color.Transparent,
            0.62f to Color.White.copy(alpha = 0.09f),
            0.7f to Color.Transparent,
            1f to Color.Transparent,
            center = c,
        ),
        r,
        c,
    )
    drawCircle(Color.White.copy(alpha = 0.08f), r - 1f, c, style = Stroke(1.5f))
    drawCircle(Color.Black.copy(alpha = 0.6f), r * LABEL_FRACTION + 1f, c, style = Stroke(r * 0.02f))
}

private fun DrawScope.drawSpindle() {
    val r = size.minDimension / 2
    drawCircle(Color(0xFF2A2A2A), r * 0.045f, center)
    drawCircle(Color(0xFFC8C8C8), r * 0.026f, center)
}

private fun DrawScope.drawTonearm(angle: Float) {
    val w = size.width
    val pivot = Offset(w * 0.93f, size.height * 0.1f)
    val end = Offset(pivot.x, pivot.y + w * 0.6f)
    rotate(angle, pivot) {
        // Shadow, arm, and a highlight along it.
        drawLine(Color.Black.copy(alpha = 0.35f), pivot + Offset(w * 0.012f, w * 0.012f), end + Offset(w * 0.012f, w * 0.012f), w * 0.02f, StrokeCap.Round)
        drawLine(Color(0xFFA6A6A6), pivot, end, w * 0.018f, StrokeCap.Round)
        drawLine(Color.White.copy(alpha = 0.4f), pivot + Offset(-w * 0.004f, 0f), end + Offset(-w * 0.004f, 0f), w * 0.005f, StrokeCap.Round)
        // Head shell with the needle, and the counterweight behind the pivot.
        drawRoundRect(Color(0xFF6E6E6E), Offset(end.x - w * 0.03f, end.y - w * 0.01f), Size(w * 0.06f, w * 0.09f), CornerRadius(w * 0.012f))
        drawRoundRect(Color(0xFF505050), Offset(pivot.x - w * 0.032f, pivot.y - w * 0.085f), Size(w * 0.064f, w * 0.065f), CornerRadius(w * 0.014f))
    }
    drawCircle(Color(0xFF3A3A3A), w * 0.048f, pivot)
    drawCircle(Color(0xFFB5B5B5), w * 0.024f, pivot)
}

// ---- CD: the cover printed on a spinning disc, with a rainbow sheen and a hole ----

@Composable
private fun DiscCover(art: CoverArtSlot, m: CoverMotion, glow: Color, modifier: Modifier) {
    Box(modifier.coverGlow(glow) { m.pulse }) {
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxSize(0.96f)
                .graphicsLayer {
                    val s = 1f + 0.015f * m.pulse
                    scaleX = s
                    scaleY = s
                    // Its own layer, so the hole in the middle can be cut out.
                    compositingStrategy = CompositingStrategy.Offscreen
                },
        ) {
            art(Modifier
                    .matchParentSize()
                    .graphicsLayer { rotationZ = m.spin }
                    .clip(CircleShape), CircleShape
            )
            Canvas(Modifier.matchParentSize()) { drawDiscShine() }
        }
    }
}

private fun DrawScope.drawDiscShine() {
    val r = size.minDimension / 2
    val c = center
    val rainbow = listOf(
        Color(0xFFFF5A5A), Color(0xFFFFD45A), Color(0xFF6BFF8A), Color(0xFF5AD8FF),
        Color(0xFF7A6BFF), Color(0xFFFF6BE0), Color(0xFFFF5A5A),
    ).map { it.copy(alpha = 0.2f) }
    drawCircle(Brush.sweepGradient(rainbow, c), r, c)
    drawCircle(
        Brush.sweepGradient(
            0f to Color.Transparent,
            0.11f to Color.White.copy(alpha = 0.28f),
            0.15f to Color.Transparent,
            0.61f to Color.Transparent,
            0.65f to Color.White.copy(alpha = 0.2f),
            0.69f to Color.Transparent,
            1f to Color.Transparent,
            center = c,
        ),
        r,
        c,
    )
    // The clear plastic ring in the middle, then the hole.
    drawCircle(Color(0xFFE6E6E6).copy(alpha = 0.6f), r * 0.3f, c)
    drawCircle(Color.White.copy(alpha = 0.45f), r * 0.3f, c, style = Stroke(r * 0.012f))
    drawCircle(Color.Black.copy(alpha = 0.2f), r * 0.19f, c, style = Stroke(r * 0.01f))
    drawCircle(Color.Black, r * 0.12f, c, blendMode = BlendMode.Clear)
    drawCircle(Color.White.copy(alpha = 0.3f), r * 0.99f, c, style = Stroke(r * 0.018f))
}

// ---- Beat: bounces on the beat ----

@Composable
private fun BeatCover(art: CoverArtSlot, m: CoverMotion, glow: Color, modifier: Modifier, shape: Shape) {
    val ring = if (glow.alpha == 0f) Color.White else glow
    Box(
        modifier.drawBehind {
            val b = m.beat
            val radius = size.minDimension * (0.64f + 0.16f * b)
            drawCircle(
                Brush.radialGradient(
                    listOf(ring.copy(alpha = 0.22f + 0.5f * b), Color.Transparent),
                    center = center,
                    radius = radius,
                ),
                radius,
            )
            if (b > 0.02f) {
                drawCircle(ring.copy(alpha = 0.55f * b), size.minDimension * (0.52f + 0.2f * (1f - b)), style = Stroke(3.dp.toPx() * b + 1f))
            }
        },
    ) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    val s = 1f + 0.07f * m.beat + 0.02f * m.pulse
                    scaleX = s
                    scaleY = s
                    rotationZ = (if (m.beats % 2 == 0) 1f else -1f) * 2.2f * m.beat
                }
                .clip(shape),
        ) {
            art(Modifier.matchParentSize(), RectangleShape)
            Box(Modifier.matchParentSize().graphicsLayer { alpha = m.beat }.background(Color.White.copy(alpha = 0.12f)))
        }
    }
}

// ---- 3D tilt: floats and tilts, with a moving shine ----

@Composable
private fun TiltCover(art: CoverArtSlot, m: CoverMotion, modifier: Modifier, shape: Shape) {
    val density = LocalDensity.current.density
    Box(
        modifier.drawBehind {
            // Its shadow on the "floor", smaller while the cover floats higher.
            val lift = 0.5f + 0.5f * sin(m.seconds * TAU / 5f)
            val w = size.width * (0.82f - 0.08f * lift)
            drawOval(
                Brush.radialGradient(
                    listOf(Color.Black.copy(alpha = 0.45f - 0.15f * lift), Color.Transparent),
                    center = Offset(size.width / 2, size.height * 1.03f),
                    radius = w / 2,
                ),
                topLeft = Offset((size.width - w) / 2, size.height * 0.98f),
                size = Size(w, size.height * 0.1f),
            )
        },
    ) {
        Box(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    val t = m.seconds
                    rotationX = 8f * sin(t * TAU / 9f)
                    rotationY = 11f * sin(t * TAU / 13f + 1f)
                    translationY = -size.height * 0.018f * (1f + sin(t * TAU / 5f))
                    val s = 0.96f + 0.02f * m.pulse
                    scaleX = s
                    scaleY = s
                    cameraDistance = 14f * density
                }
                .clip(shape),
        ) {
            art(Modifier.matchParentSize(), RectangleShape)
            Canvas(Modifier.matchParentSize()) {
                // A glossy shine that slides across as it tilts.
                val x = size.width * (-0.35f + 0.5f * (1f + sin(m.seconds * TAU / 13f + 1f)) / 2f * 1.6f)
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.16f), Color.Transparent),
                        start = Offset(x, 0f),
                        end = Offset(x + size.width * 0.5f, size.height),
                    ),
                )
            }
        }
    }
}

// ---- Ripples: rings ripple out from the cover on the beat ----

@Composable
private fun RippleCover(art: CoverArtSlot, m: CoverMotion, glow: Color, modifier: Modifier, shape: Shape) {
    val color = if (glow.alpha == 0f) Color.White else glow
    Box(
        modifier.drawBehind {
            val corner = 10.dp.toPx()
            val now = m.ringClock
            for (born in m.rings) {
                val age = now - born
                if (age < 0f || age > RING_SECONDS) continue
                val p = age / RING_SECONDS
                val eased = 1f - (1f - p).pow(3)
                val grow = size.minDimension * 0.3f * eased
                drawRoundRect(
                    color.copy(alpha = 0.6f * (1f - p).pow(1.5f)),
                    topLeft = Offset(-grow, -grow),
                    size = Size(size.width + 2 * grow, size.height + 2 * grow),
                    cornerRadius = CornerRadius(corner + grow),
                    style = Stroke((3.dp.toPx() * (1f - p)).coerceAtLeast(1f)),
                )
            }
        },
    ) {
        art(Modifier
                .matchParentSize()
                .graphicsLayer {
                    val s = 1f + 0.03f * m.pulse + 0.02f * m.beat
                    scaleX = s
                    scaleY = s
                }, shape
        )
    }
}

// ---- Cassette: the cover as the label of a tape whose reels turn ----

@Composable
private fun CassetteCover(art: CoverArtSlot, m: CoverMotion, glow: Color, modifier: Modifier) {
    Box(modifier.coverGlow(glow) { m.pulse }, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(CASSETTE_RATIO)
                .graphicsLayer {
                    val s = 1f + 0.012f * m.pulse
                    scaleX = s
                    scaleY = s
                },
        ) {
            Canvas(Modifier.matchParentSize()) { drawCassetteBody() }
            // The label across the top, with the window for the reels in its middle.
            art(
                Modifier
                    .align(BiasAlignment(0f, -0.62f))
                    .fillMaxWidth(0.88f)
                    .fillMaxHeight(0.6f)
                    .clip(RoundedCornerShape(6.dp)),
                RoundedCornerShape(6.dp),
            )
            Canvas(Modifier.matchParentSize()) { drawCassetteReels(m.spin, m.seconds) }
        }
    }
}

private fun DrawScope.drawCassetteBody() {
    val w = size.width
    val h = size.height
    val corner = CornerRadius(w * 0.045f)
    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF34343A), Color(0xFF1B1B1F))), cornerRadius = corner)
    drawRoundRect(Color.White.copy(alpha = 0.1f), cornerRadius = corner, style = Stroke(w * 0.006f))
    // The raised part at the bottom, where the tape runs past the heads.
    val bottom = Path().apply {
        moveTo(w * 0.2f, h * 0.76f)
        lineTo(w * 0.8f, h * 0.76f)
        lineTo(w * 0.86f, h * 0.995f)
        lineTo(w * 0.14f, h * 0.995f)
        close()
    }
    drawPath(bottom, Color(0xFF26262B))
    drawPath(bottom, Color.White.copy(alpha = 0.07f), style = Stroke(w * 0.004f))
    for (x in floatArrayOf(0.33f, 0.67f)) drawCircle(Color(0xFF0E0E10), w * 0.022f, Offset(w * x, h * 0.88f))
    for (x in floatArrayOf(0.45f, 0.55f)) drawRect(Color(0xFF0E0E10), Offset(w * x - w * 0.012f, h * 0.85f), Size(w * 0.024f, h * 0.05f))
    // Four screws.
    for ((x, y) in listOf(0.04f to 0.06f, 0.96f to 0.06f, 0.04f to 0.94f, 0.96f to 0.94f)) {
        drawCircle(Color(0xFF55555C), w * 0.014f, Offset(w * x, h * y))
        drawLine(Color(0xFF1B1B1F), Offset(w * x - w * 0.008f, h * y), Offset(w * x + w * 0.008f, h * y), w * 0.004f)
    }
}

private fun DrawScope.drawCassetteReels(spin: Float, seconds: Float) {
    val w = size.width
    val h = size.height
    val window = Size(w * 0.5f, h * 0.24f)
    val topLeft = Offset((w - window.width) / 2, h * 0.395f - window.height / 2)
    val corner = CornerRadius(window.height / 2)
    drawRoundRect(Color(0xF0141416), topLeft, window, corner)
    // Tape wound on each reel: one side slowly fills while the other empties.
    val played = 0.5f + 0.4f * sin(seconds * TAU / 600f)
    val hub = w * 0.05f
    val most = window.height * 0.62f
    clipRect(topLeft.x, topLeft.y, topLeft.x + window.width, topLeft.y + window.height) {
        for ((x, full) in listOf(0.345f to 1f - played, 0.655f to played)) {
            val c = Offset(w * x, topLeft.y + window.height / 2)
            drawCircle(Color(0xFF3A2A20), hub + (most - hub) * full, c)
            drawCircle(Color.Black.copy(alpha = 0.25f), hub + (most - hub) * full, c, style = Stroke(w * 0.003f))
        }
    }
    for (x in floatArrayOf(0.345f, 0.655f)) {
        val c = Offset(w * x, topLeft.y + window.height / 2)
        drawCircle(Color(0xFFEDEDED), hub, c)
        rotate(spin, c) {
            for (i in 0 until 6) {
                rotate(i * 60f, c) {
                    drawRect(Color(0xFF6A6A70), Offset(c.x - hub * 0.12f, c.y - hub * 0.95f), Size(hub * 0.24f, hub * 0.38f))
                }
            }
        }
        drawCircle(Color(0xFF2A2A2E), hub * 0.42f, c)
    }
    drawRoundRect(Color.White.copy(alpha = 0.18f), topLeft, window, corner, style = Stroke(w * 0.004f))
}

// ---- Neon: a light in the cover's colours runs around its edge ----

@Composable
private fun NeonCover(art: CoverArtSlot, m: CoverMotion, glow: Color, modifier: Modifier, shape: Shape) {
    // Covers often give dark colours: the same colour, but at full brightness, so it reads as light.
    val color = if (glow.alpha == 0f) Color(0xFF7DF9FF) else neon(glow)
    Box(
        modifier.drawBehind {
            val c = center
            val turn = (m.seconds * 80f) % 360f
            val power = (0.75f + 0.3f * m.beat + 0.2f * m.pulse).coerceAtMost(1f)
            val shader = android.graphics.SweepGradient(
                c.x, c.y,
                intArrayOf(
                    Color.Transparent.toArgb(), color.toArgb(), Color.White.toArgb(), color.toArgb(),
                    Color.Transparent.toArgb(), color.toArgb(), Color.Transparent.toArgb(),
                ),
                floatArrayOf(0f, 0.12f, 0.2f, 0.28f, 0.5f, 0.75f, 1f),
            ).apply { setLocalMatrix(android.graphics.Matrix().apply { setRotate(turn, c.x, c.y) }) }
            val brush = ShaderBrush(shader)
            val corner = 12.dp.toPx()
            // Wide and faint outside, thin and bright on the edge: it glows.
            for ((width, alpha) in listOf(34.dp to 0.12f, 20.dp to 0.22f, 10.dp to 0.45f, 4.dp to 0.85f, 2.dp to 1f)) {
                val grow = width.toPx() / 4
                drawRoundRect(
                    brush,
                    topLeft = Offset(-grow, -grow),
                    size = Size(size.width + 2 * grow, size.height + 2 * grow),
                    cornerRadius = CornerRadius(corner + grow),
                    alpha = alpha * power,
                    style = Stroke(width.toPx()),
                )
            }
        },
    ) {
        art(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    val s = 1f + 0.02f * m.pulse + 0.015f * m.beat
                    scaleX = s
                    scaleY = s
                },
            shape,
        )
    }
}

/** [color] as a neon light: its hue, vivid and at full brightness. */
private fun neon(color: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toArgb(), hsv)
    hsv[1] = hsv[1].coerceAtLeast(0.6f)
    hsv[2] = 1f
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/** Draws the cover (picture or moving artwork) with a modifier and shape. */
private typealias CoverArtSlot = @Composable (Modifier, Shape) -> Unit

private const val TAU = (2 * PI).toFloat()
private const val LABEL_FRACTION = 0.4f
private const val ARM_ON_RECORD = 14f
private const val ARM_AT_REST = -8f
private const val RING_SECONDS = 1.6f
private const val CASSETTE_RATIO = 1.56f

/**
 * Light over the cover, moving with the music: a row of loudness bars along the bottom, three
 * drifting wave bands that rise and brighten with the loudness, a ring spreading from the middle on
 * every beat, specks of light drifting up through the artwork, and a row of dots bouncing along the
 * bottom. Which of those show is up to
 * [style], so the listener picks what they want over the cover. Drawn with [BlendMode.Screen], so
 * it lights the picture instead of hiding it. [motion] is read inside the draw scope, so only this
 * canvas redraws each frame.
 */
@Composable
private fun CoverVisualizer(glow: Color, motion: CoverMotion, shape: Shape, style: VisualizerStyle) {
    val tint = if (glow.alpha == 0f) Color.White else glow
    Canvas(Modifier.fillMaxSize().clip(shape)) {
        val w = size.width
        val h = size.height
        val t = motion.seconds
        val pulse = motion.pulse
        val beat = motion.beat
        val waves = style == VisualizerStyle.Waves || style == VisualizerStyle.All
        val lights = style == VisualizerStyle.Lights || style == VisualizerStyle.All
        val bars = style == VisualizerStyle.Bars || style == VisualizerStyle.All
        val dots = style == VisualizerStyle.Dots || style == VisualizerStyle.All
        // The crests sit higher and higher as the song gets louder.
        val lift = h * (0.02f + 0.09f * pulse + 0.03f * beat)

        fun crest(yBase: Float, amp: Float, frequency: Float, speed: Float, phase: Float): Path {
            val path = Path()
            val steps = 56
            for (i in 0..steps) {
                val u = i / steps.toFloat()
                // Two sines at different speeds, so the line rolls instead of sliding.
                val y = yBase +
                    sin(u * TAU * frequency + t * speed + phase) * amp +
                    sin(u * TAU * frequency * 2.7f - t * speed * 1.3f + phase) * amp * 0.32f
                if (i == 0) path.moveTo(w * u, y) else path.lineTo(w * u, y)
            }
            return path
        }

        fun band(
            yBaseFraction: Float,
            ampFraction: Float,
            frequency: Float,
            speed: Float,
            phase: Float,
            color: Color,
            fillAlpha: Float,
            lineAlpha: Float,
        ) {
            val yBase = h * yBaseFraction - lift
            val amp = h * ampFraction * (0.65f + 0.7f * pulse)
            val line = crest(yBase, amp, frequency, speed, phase)
            val body = Path().apply {
                addPath(line)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = body,
                brush = Brush.verticalGradient(
                    colors = listOf(color.copy(alpha = fillAlpha), Color.Transparent),
                    startY = yBase - amp,
                    endY = h,
                ),
                blendMode = BlendMode.Screen,
            )
            drawPath(
                path = line,
                color = color.copy(alpha = lineAlpha),
                style = Stroke(width = 1.5.dp.toPx()),
                blendMode = BlendMode.Screen,
            )
        }

        if (waves) {
            // Back to front: a wide quiet swell, a white glint, and a bright rolling crest.
            band(0.54f, 0.070f, 1.15f, 1.05f, 0f, tint, fillAlpha = 0.26f, lineAlpha = 0.28f)
            band(0.65f, 0.055f, 1.60f, 1.45f, 1.7f, Color.White, fillAlpha = 0.16f, lineAlpha = 0.34f)
            band(0.76f, 0.045f, 2.20f, 1.85f, 3.1f, tint, fillAlpha = 0.34f, lineAlpha = 0.55f)
        }

        // One ring per beat, opening out and fading as it goes.
        if (lights && beat > 0.01f) {
            drawCircle(
                color = Color.White.copy(alpha = 0.26f * beat),
                radius = size.minDimension * (0.22f + 0.42f * (1f - beat)),
                center = Offset(w / 2, h * 0.55f),
                style = Stroke(width = (1f + 4f * beat) * density),
                blendMode = BlendMode.Screen,
            )
        }

        // The bars, in front of the artwork where they can be seen: each one trails the one before
        // it, so the row reads as recent history of the music.
        val barCount = 12
        val slot = w / barCount
        val barWidth = slot * 0.5f
        val barsFloor = h * 0.96f
        val barsSpan = h * 0.24f
        val barTint = if (glow.alpha == 0f) Color.White else tint
        if (bars) for (i in 0 until barCount) {
            val level = AudioLevel.at(System.nanoTime() - i * 40_000_000L)
            val barHeight = (0.2f + 0.8f * level * (0.7f + 0.3f * pulse)).coerceIn(0.1f, 1f) * barsSpan
            val left = i * slot + (slot - barWidth) / 2f
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(barTint.copy(alpha = 0.85f), Color.White.copy(alpha = 0.45f)),
                    startY = barsFloor - barHeight,
                    endY = barsFloor,
                ),
                topLeft = Offset(left, barsFloor - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2),
                blendMode = BlendMode.Screen,
            )
        }

        // The dots: the same recent loudness as the bars, as bouncing balls instead of bars.
        // Alternating the cover's glow colour with white keeps the row readable on any artwork.
        if (dots) for (i in 0 until barCount) {
            val level = AudioLevel.at(System.nanoTime() - i * 40_000_000L)
            val heightFrac = (0.18f + 0.82f * level * (0.7f + 0.3f * pulse)).coerceIn(0.12f, 1f)
            drawCircle(
                color = (if (i % 2 == 0) tint else Color.White).copy(alpha = 0.35f + 0.55f * heightFrac),
                radius = slot * (0.13f + 0.10f * heightFrac),
                center = Offset(i * slot + slot / 2f, barsFloor - heightFrac * barsSpan * 0.72f),
                blendMode = BlendMode.Screen,
            )
        }

        // Specks of light drifting up through the picture, quicker while it is loud.
        if (lights) for (i in 0 until 14) {
            val seed = (i * 0.618f) % 1f
            val rise = (t * (0.045f + 0.015f * (i % 4)) + seed) % 1f
            val sway = sin(t * 0.6f + i * 1.7f) * 0.10f
            val x = w * (((seed + sway) % 1f + 1f) % 1f)
            val alpha = (0.10f + 0.34f * pulse) * (1f - rise) * (0.4f + 0.6f * ((i * 7) % 3) / 2f)
            drawCircle(
                color = Color.White.copy(alpha = alpha),
                radius = (0.7f + 0.45f * (i % 3)) * density,
                center = Offset(x, h * (1f - rise)),
                blendMode = BlendMode.Screen,
            )
        }
    }
}
