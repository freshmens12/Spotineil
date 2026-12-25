package com.spotineil.core.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.theme.LocalReduceMotion
import com.spotineil.core.designsystem.theme.appFontFamily
import com.spotineil.core.model.LyricLine
import com.spotineil.core.model.Lyrics
import com.spotineil.core.model.LyricsAnimation
import com.spotineil.core.model.LyricsAppearance
import com.spotineil.core.model.LyricsHighlight
import com.spotineil.core.model.LyricsLayout
import com.spotineil.core.model.LyricsWeight
import com.spotineil.core.player.video.MusicVideoState

/**
 * The Immersive cover's full-screen lyrics: the phone turned sideways, the music video (or the
 * song's artwork) as a backdrop, clear while a music video plays (the artwork stays darkened), the
 * video fitted into a square on the left with the title under it and the synced lyrics on
 * the right (about 40/60) over a shade the person picks in Settings (off by default). This is the small shared version of the lyrics panel: the same
 * [Lyrics] data and [LyricsAppearance] settings, and the song's own sync offset applied before
 * a line is picked or tapped. Unsynced lyrics are plain scrollable text; a song without lyrics
 * says so in the middle. Tapping an empty area shows or hides the controls (close and transport);
 * the transport pill also carries back/forward 10 seconds ([onSeekBy]) and a hide/show button
 * that leaves only the (then lighter-dimmed) background video or artwork on screen.
 * The close button and Back both return to the portrait player. The screen stays on while this
 * is open. While party mode is locked ([transportLocked]) nothing here can pause, skip or seek.
 */
@Composable
fun ImmersiveFullScreenLyrics(
    imageUrl: String?,
    title: String?,
    artist: String?,
    lyrics: Lyrics?,
    positionMs: Long,
    offsetMs: Long,
    appearance: LyricsAppearance,
    isPlaying: Boolean,
    transportLocked: Boolean,
    onSeek: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: (() -> Unit)?,
    onPrevious: (() -> Unit)?,
    onClose: () -> Unit,
    onSeekBy: ((Long) -> Unit)? = null,
) {
    val activity = LocalContext.current.findActivityCompat()
    DisposableEffect(activity) {
        val before = activity?.requestedOrientation
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { if (before != null) activity.requestedOrientation = before }
    }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        WholeScreen()
        val view = LocalView.current
        DisposableEffect(view) {
            val before = view.keepScreenOn
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = before }
        }
        val controls = rememberControlsState(isPlaying)
        LaunchedEffect(Unit) { controls.show() }
        // The pill's hide button: only the background stays on screen (dimmed more lightly).
        var hideLyrics by remember { mutableStateOf(false) }
        // The music video, when "Video" is chosen and one can play along: the full-screen
        // background gets the main player's picture (its best size, so it stays sharp) and the
        // small left square gets the player's synced smallest-size mirror (see MusicVideoPicture),
        // so both places play smoothly at full frame rate.
        val nowPlayingVideo = rememberNowPlayingVideo()
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clipToBounds()
                .pointerInput(Unit) { detectTapGestures(onTap = { controls.toggle() }) }
                .testTag("immersive_full_screen"),
        ) {
            // Behind everything, clear: the music video playing when "Video" is chosen
            // and one is ready, else the darkened artwork. The video also plays fitted in the left square.
            val videoShowing = nowPlayingVideo?.showing == true
            if (videoShowing) {
                val player = nowPlayingVideo.player
                val cutX by animateFloatAsState(player.steadyBars.x, tween(500), label = "side bars")
                val cutY by animateFloatAsState(player.steadyBars.y, tween(500), label = "top bars")
                Box(
                    Modifier.fillMaxSize().clipToBounds().testTag("immersive_video_background"),
                    contentAlignment = Alignment.Center,
                ) {
                    MusicVideoPicture(
                        player,
                        Modifier.videoSize(0.dp, true) {
                            player.ratio * (1f - 2 * cutX) / (1f - 2 * cutY)
                        },
                        cutX = { cutX },
                        cutY = { cutY },
                    )
                }
            } else {
                CoverImage(imageUrl, null, Modifier.fillMaxSize(), shape = RectangleShape)
            }
            // A music video stays completely clear (no dim layer). Artwork stays darkened behind
            // the words; hiding the words eases it back.
            if (!videoShowing) {
                val dimAlpha by animateFloatAsState(if (hideLyrics) 0.35f else 0.78f, tween(300), label = "immersive dim")
                Box(
                    Modifier.fillMaxSize().background(
                        Color.Black.copy(alpha = dimAlpha),
                    ),
                )
            }

            val videoSide = (maxWidth * 0.30f).coerceAtMost(maxHeight * 0.52f)
            if (!hideLyrics) {
            Row(
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Left ~40%: the music video plays here when Video is on, else the song's cover in
                // the person's chosen cover style and visualizer, with the title and artist centred
                // underneath; the message when Video is on but there is no music video.
                Column(
                    Modifier.weight(0.4f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val noVideoMessage = if (
                        nowPlayingVideo != null && nowPlayingVideo.wanted && nowPlayingVideo.ready == null
                    ) {
                        when (nowPlayingVideo.state) {
                            MusicVideoState.NotFound -> stringResource(R.string.ui_video_none)
                            MusicVideoState.OutOfStep -> stringResource(R.string.ui_video_out_of_step)
                            else -> null
                        }
                    } else {
                        null
                    }
                    when {
                        nowPlayingVideo?.showing == true -> {
                            val player = nowPlayingVideo.player
                            val cutX by animateFloatAsState(player.steadyBars.x, tween(500), label = "side bars")
                            val cutY by animateFloatAsState(player.steadyBars.y, tween(500), label = "top bars")
                            Box(
                                Modifier
                                    .size(videoSide)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.45f))
                                    .testTag("immersive_video"),
                                contentAlignment = Alignment.Center,
                            ) {
                                MusicVideoPicture(
                                    player,
                                    Modifier.videoSize(0.dp, false) {
                                        player.ratio * (1f - 2 * cutX) / (1f - 2 * cutY)
                                    },
                                    cutX = { cutX },
                                    cutY = { cutY },
                                    mirror = true,
                                )
                            }
                        }
                        noVideoMessage != null -> {
                            Box(
                                Modifier
                                    .size(videoSide)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.Black.copy(alpha = 0.6f))
                                    .testTag("immersive_no_video"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    noVideoMessage,
                                    color = Color.White,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                        // The normal full-screen view: the song's cover as the selected cover
                        // style and visualizer (same LivingCover as every player screen).
                        else -> {
                            LivingCover(
                                imageUrl = imageUrl,
                                contentDescription = title,
                                isPlaying = isPlaying,
                                modifier = Modifier.size(videoSide).testTag("immersive_cover"),
                                shape = RoundedCornerShape(12.dp),
                                visualizerInImmersive = true,
                            )
                        }
                    }
                    Text(
                        title.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 12.dp).fillMaxWidth().testTag("immersive_title"),
                    )
                    Text(
                        artist.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.75f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                // Right ~60%: the words, over the shade picked in Settings (none by default).
                Box(
                    Modifier
                        .weight(0.6f)
                        .fillMaxHeight()
                        .background(Color.Black.copy(alpha = appearance.shade.alpha), RoundedCornerShape(16.dp)),
                ) {
                    ImmersiveLyricsList(
                        lyrics = lyrics,
                        positionMs = positionMs,
                        offsetMs = offsetMs,
                        appearance = appearance,
                        transportLocked = transportLocked,
                        onSeek = onSeek,
                    )
                }
            }
            }

            AnimatedVisibility(
                controls.visible,
                Modifier.fillMaxSize(),
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(250)),
            ) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding().testTag("immersive_full_controls")) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.align(Alignment.TopStart).padding(4.dp).testTag("immersive_close"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.ui_video_exit_full_screen))
                        }
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 16.dp)
                                .clip(RoundedCornerShape(28.dp))
                                .background(Color.Black.copy(alpha = 0.45f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("immersive_transport_pill"),
                        ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = { onPrevious?.invoke(); controls.show() },
                                enabled = !transportLocked && onPrevious != null,
                                modifier = Modifier.testTag("immersive_previous"),
                            ) {
                                Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.ui_video_previous))
                            }
                            IconButton(
                                onClick = { onSeekBy?.invoke(-10_000L); controls.show() },
                                enabled = !transportLocked && onSeekBy != null,
                                modifier = Modifier.testTag("immersive_back_10"),
                            ) {
                                Icon(Icons.Rounded.Replay10, stringResource(R.string.ui_video_back_10))
                            }
                            IconButton(
                                onClick = { if (!transportLocked) onTogglePlayPause(); controls.show() },
                                enabled = !transportLocked,
                                modifier = Modifier.testTag("immersive_play_pause"),
                            ) {
                                Icon(
                                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    stringResource(if (isPlaying) R.string.ui_video_pause else R.string.ui_video_play),
                                )
                            }
                            IconButton(
                                onClick = { onSeekBy?.invoke(10_000L); controls.show() },
                                enabled = !transportLocked && onSeekBy != null,
                                modifier = Modifier.testTag("immersive_forward_10"),
                            ) {
                                Icon(Icons.Rounded.Forward10, stringResource(R.string.ui_video_forward_10))
                            }
                            IconButton(
                                onClick = { onNext?.invoke(); controls.show() },
                                enabled = !transportLocked && onNext != null,
                                modifier = Modifier.testTag("immersive_next"),
                            ) {
                                Icon(Icons.Rounded.SkipNext, stringResource(R.string.ui_video_next))
                            }
                            // Hiding the words and the square is only a view choice, so a party
                            // lock does not disable it.
                            IconButton(
                                onClick = { hideLyrics = !hideLyrics; controls.show() },
                                modifier = Modifier.testTag("immersive_hide_lyrics"),
                            ) {
                                Icon(
                                    if (hideLyrics) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                    stringResource(if (hideLyrics) R.string.ui_lyrics_show else R.string.ui_lyrics_hide),
                                )
                            }
                        }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImmersiveLyricsList(
    lyrics: Lyrics?,
    positionMs: Long,
    offsetMs: Long,
    appearance: LyricsAppearance,
    transportLocked: Boolean,
    onSeek: (Long) -> Unit,
) {
    val usable = lyrics?.takeIf { !it.isInstrumental && it.lines.any { line -> line.text.isNotBlank() } }
    if (usable == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.ui_lyrics_not_available),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.75f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp).testTag("immersive_lyrics_empty"),
            )
        }
        return
    }

    val effectiveMs = positionMs - offsetMs
    val current = usable.indexAt(effectiveMs)
    val centered = appearance.layout == LyricsLayout.Centered || appearance.layout == LyricsLayout.Karaoke
    val layoutScale = if (appearance.layout == LyricsLayout.Karaoke) 1.3f else 1f
    val activeBase = appearance.activeColor.argb?.let { Color(it) } ?: Color.White
    val inactiveBase = appearance.inactiveColor.argb?.let { Color(it) } ?: Color.White
    val baseStyle = MaterialTheme.typography.headlineSmall

    fun lineFraction(i: Int): Float {
        val line = usable.lines.getOrNull(i) ?: return 0f
        val end = usable.lines.getOrNull(i + 1)?.timeMs ?: (line.timeMs + 4_000L)
        if (end <= line.timeMs) return 1f
        return ((effectiveMs - line.timeMs).toFloat() / (end - line.timeMs)).coerceIn(0f, 1f)
    }

    fun lineStyle(active: Boolean): TextStyle = baseStyle.copy(
        fontFamily = appearance.font?.let { appFontFamily(it) } ?: baseStyle.fontFamily,
        fontSize = (baseStyle.fontSize.value * appearance.fontScale * layoutScale * if (active) 1.18f else 1f).coerceIn(12f, 72f).sp,
        fontWeight = when (appearance.weight) {
            LyricsWeight.Follow -> if (active) FontWeight.ExtraBold else FontWeight.Bold
            LyricsWeight.Normal -> FontWeight.Normal
            LyricsWeight.Bold -> FontWeight.Bold
            LyricsWeight.ExtraBold -> FontWeight.ExtraBold
        },
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        shadow = if (active && appearance.highlight == LyricsHighlight.Glow) {
            Shadow(color = activeBase, offset = androidx.compose.ui.geometry.Offset.Zero, blurRadius = 16f)
        } else null,
    )

    @Composable
    fun LineText(i: Int, line: LyricLine) {
        val active = usable.isSynced && i == current
        val past = usable.isSynced && i < current
        val frac = if (active) lineFraction(i) else 0f
        val reduceMotion = LocalReduceMotion.current
        val enter = remember(line.timeMs, appearance.animation) { Animatable(1f) }
        LaunchedEffect(active, appearance.animation, reduceMotion) {
            if (active && appearance.animation != LyricsAnimation.None && !reduceMotion) {
                enter.snapTo(0f)
                enter.animateTo(1f, tween(420))
            }
        }
        val targetColor = when {
            !usable.isSynced -> inactiveBase.copy(alpha = 0.85f)
            active -> when (appearance.highlight) {
                LyricsHighlight.Gradient -> lerp(inactiveBase.copy(alpha = 0.6f), activeBase, frac)
                LyricsHighlight.WordReveal -> inactiveBase.copy(alpha = 0.6f)
                else -> activeBase
            }
            past -> inactiveBase.copy(alpha = 0.55f)
            else -> inactiveBase.copy(alpha = 0.35f)
        }
        val color by animateColorAsState(
            targetColor,
            animationSpec = if (reduceMotion) snap() else spring(),
            label = "immersive lyric",
        )
        val styledText: AnnotatedString? = if (active && appearance.highlight == LyricsHighlight.WordReveal) {
            val plain = line.text.ifBlank { "♪" }
            val words = plain.split(" ")
            val shown = ((frac * words.size).toInt() + if (frac > 0f) 1 else 0).coerceIn(0, words.size)
            buildAnnotatedString {
                words.forEachIndexed { wi, word ->
                    withStyle(SpanStyle(color = if (wi < shown) activeBase else inactiveBase.copy(alpha = 0.45f))) { append(word) }
                    if (wi < words.lastIndex) append(" ")
                }
            }
        } else null
        Column(
            Modifier.graphicsLayer {
                if (active) {
                    when (appearance.animation) {
                        LyricsAnimation.Fade, LyricsAnimation.WordReveal -> alpha = enter.value
                        LyricsAnimation.SlideUp -> {
                            translationY = (1f - enter.value) * 36f
                            alpha = enter.value
                        }
                        LyricsAnimation.Scale -> {
                            val s = 0.92f + 0.08f * enter.value
                            scaleX = s
                            scaleY = s
                            alpha = enter.value
                        }
                        LyricsAnimation.None -> Unit
                    }
                }
            },
        ) {
            Text(
                text = styledText ?: AnnotatedString(line.text.ifBlank { "♪" }),
                style = lineStyle(active),
                color = color,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = usable.isSynced && !transportLocked) { onSeek(line.timeMs + offsetMs) }
                    .padding(vertical = 10.dp, horizontal = 4.dp)
                    .testTag("immersive_lyric_$i"),
            )
            if (active && appearance.highlight == LyricsHighlight.Underline) {
                Box(
                    Modifier
                        .fillMaxWidth(frac.coerceAtLeast(0.02f))
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(activeBase),
                )
            }
        }
    }

    // Focused/Karaoke layouts keep the previous, current and next lines only.
    val windowed = usable.isSynced && (
        appearance.layout == LyricsLayout.Focused || appearance.layout == LyricsLayout.Karaoke
        )
    val pairs: List<Pair<Int, LyricLine>> = if (windowed) {
        if (current < 0) {
            usable.lines.firstOrNull()?.let { listOf(0 to it) }.orEmpty()
        } else {
            ((current - 1).coerceAtLeast(0)..(current + 1).coerceAtMost(usable.lines.lastIndex))
                .map { it to usable.lines[it] }
        }
    } else {
        usable.lines.withIndex().map { it.index to it.value }
    }

    // Current-only layout: one big line in the middle instead of the list.
    if (appearance.layout == LyricsLayout.CurrentOnly && usable.isSynced) {
        Box(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            val idx = current.coerceAtLeast(0)
            usable.lines.getOrNull(idx)?.let { LineText(idx, it) }
        }
        return
    }

    val listState = rememberLazyListState()
    val reduceMotion = LocalReduceMotion.current
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var lastUserScroll by remember { mutableLongStateOf(0L) }
    if (isDragged) lastUserScroll = System.currentTimeMillis()
    LaunchedEffect(current) {
        if (!usable.isSynced || current < 0 || windowed) return@LaunchedEffect
        if (System.currentTimeMillis() - lastUserScroll < 3_000) return@LaunchedEffect
        val viewport = listState.layoutInfo.viewportSize.height
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == current }
        // Reduce motion: the list still follows the song, without the glide.
        if (reduceMotion) {
            if (info != null) {
                listState.animateScrollBy((info.offset - viewport / 3).toFloat(), snap())
            } else {
                listState.scrollToItem(current, -viewport / 3)
            }
        } else if (info != null) {
            listState.animateScrollBy((info.offset - viewport / 3).toFloat())
        } else {
            listState.animateScrollToItem(current, -viewport / 3)
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("immersive_lyrics_list"),
        contentPadding = PaddingValues(top = 88.dp, bottom = 112.dp),
    ) {
        itemsIndexed(pairs, key = { _, pair -> "${pair.first}:${pair.second.timeMs}" }) { _, pair ->
            LineText(pair.first, pair.second)
        }
    }
}

private tailrec fun android.content.Context.findActivityCompat(): android.app.Activity? = when (this) {
    is Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivityCompat()
    else -> null
}
