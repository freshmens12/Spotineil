package com.spotineil.app.ui

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import com.spotineil.core.designsystem.theme.LocalReduceMotion
import com.spotineil.core.designsystem.theme.isAppInDarkTheme
import com.spotineil.core.model.ThemeMode

/**
 * The person's own background behind every screen: a picture, or a video that loops while
 * Spotineil is open. A soft scrim keeps the text readable over it; the scrim is light in a light
 * theme and dark in a dark theme, so the theme's own text colours keep working.
 */
@Composable
fun AppBackground(
    uri: String?,
    isVideo: Boolean,
    themeMode: ThemeMode,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val dark = isAppInDarkTheme(themeMode)
    val reducedMotion = LocalReduceMotion.current
    // High contrast is flat black: the person's background picture or video is ignored.
    val mediaUri = uri?.takeIf { it.isNotBlank() && themeMode != ThemeMode.HighContrast }
    // The same Box with the same children in the same order whether or not a background is set, so
    // picking one never moves the content to another slot and resets the screen underneath.
    Box(modifier.fillMaxSize()) {
        if (mediaUri != null) {
            if (isVideo) {
                LoopingBackgroundVideo(mediaUri, Modifier.fillMaxSize(), still = reducedMotion)
            } else {
                AsyncImage(
                    model = mediaUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // A haze over the picture or video: the theme's text stays readable, and the media is
            // still clearly there.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        if (dark) Color.Black.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.55f),
                    ),
            )
        }
        content()
    }
}

/**
 * A muted video drawn behind the app, filling the screen (cropped, never letterboxed) and looping
 * for as long as the app is in front. It pauses when Spotineil leaves the foreground, so it never
 * keeps decoding — or a CPU awake — in the background.
 */
@Composable
private fun LoopingBackgroundVideo(uri: String, modifier: Modifier = Modifier, still: Boolean = false) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var videoSize by remember { mutableStateOf(VideoSize.UNKNOWN) }
    val player = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            // Muted and out of the audio focus: the background follows the person's music, it
            // never talks over it.
            setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ false)
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            // Reduce motion: a still first frame instead of a looping video.
            if (still) seekTo(0L)
            playWhenReady = !still
        }
    }
    DisposableEffect(player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> if (!still) player.play()
                Lifecycle.Event.ON_STOP -> player.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(size: VideoSize) {
                videoSize = size
            }
        }
        player.addListener(listener)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                    (view as? TextureView)?.fillWith(videoSize)
                }
            }
        },
        update = { view ->
            player.setVideoTextureView(view)
            view.fillWith(videoSize)
        },
        modifier = modifier,
    )
}

/** Scales the video so it covers the whole screen, keeping its shape (no black bars). */
private fun TextureView.fillWith(size: VideoSize) {
    if (size.width <= 0 || size.height <= 0 || width <= 0 || height <= 0) return
    val viewRatio = width.toFloat() / height
    val videoRatio = size.width.toFloat() / size.height
    if (videoRatio > viewRatio) {
        scaleX = videoRatio / viewRatio
        scaleY = 1f
    } else {
        scaleX = 1f
        scaleY = viewRatio / videoRatio
    }
    pivotX = width / 2f
    pivotY = height / 2f
}
