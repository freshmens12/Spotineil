package com.spotineil.core.ui

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.spotineil.core.player.PlaybackController
import com.spotineil.core.player.video.MusicVideoSession
import com.spotineil.core.player.video.MusicVideoState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt

/** Whether Now playing can switch to the music video (on in the app, off in previews and tests). */
val LocalMusicVideos = staticCompositionLocalOf { false }

@HiltViewModel
class MusicVideoViewModel @Inject constructor(
    val session: MusicVideoSession,
    val player: MusicVideoPlayer,
    val playback: PlaybackController,
) : ViewModel()

/** What the Now playing cover needs to know about the music video. */
internal class NowPlayingVideo(
    /** The video to show, once it can play along with the song. */
    val ready: MusicVideoState.Ready?,
    val player: MusicVideoPlayer,
    val toggle: () -> Unit,
    val playPause: () -> Unit,
    /** Where the lookup got to, so a screen can say "no music video" instead of guessing. */
    val state: MusicVideoState,
    /** Whether "Video" is the chosen side of the switch. */
    val wanted: Boolean,
) {
    /** Its picture is on screen. */
    val showing: Boolean get() = ready != null && player.showing
}

/** The music video of the song now playing, or null where videos are off. */
@Composable
internal fun rememberNowPlayingVideo(): NowPlayingVideo? {
    if (!LocalMusicVideos.current) return null
    val viewModel = hiltViewModel<MusicVideoViewModel>()
    val session = viewModel.session
    val state by session.state.collectAsStateWithLifecycle()
    val wanted by session.wanted.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Asked for a video (by tapping the cover or the button) that can't be shown: say why, once.
    val asked by session.asked.collectAsStateWithLifecycle()
    LaunchedEffect(state, asked) {
        if (!asked) return@LaunchedEffect
        val message = when (state) {
            MusicVideoState.NotFound, MusicVideoState.None -> R.string.ui_video_none
            MusicVideoState.OutOfStep -> R.string.ui_video_out_of_step
            MusicVideoState.Failed -> R.string.ui_video_failed
            else -> null
        }
        if (message != null) {
            session.show(false)
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        } else if (state is MusicVideoState.Ready) {
            session.answered()
        }
    }
    val ready = (state as? MusicVideoState.Ready)?.takeIf { wanted }
    // Only plays while the app is on screen, so nothing is downloaded in the background.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(ready, lifecycle) {
        if (ready != null) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.player.use(ready) }
    }
    return NowPlayingVideo(ready, viewModel.player, session::toggle, viewModel.playback::togglePlayPause, state, wanted)
}

/**
 * "Song | Video" for the top of the player, with a loading circle in "Video" until its picture
 * shows. Hidden when the song has no music video.
 */
@Composable
fun SongVideoSwitch(modifier: Modifier = Modifier) {
    if (!LocalMusicVideos.current) return
    val session = hiltViewModel<MusicVideoViewModel>().session
    val state by session.state.collectAsStateWithLifecycle()
    val wanted by session.wanted.collectAsStateWithLifecycle()
    val loading by session.loading.collectAsStateWithLifecycle()
    val shown = when (state) {
        is MusicVideoState.Available, is MusicVideoState.Preparing, is MusicVideoState.Ready -> true
        // On "Video" it stays while the next song's video is looked up, instead of blinking.
        MusicVideoState.Searching -> wanted
        else -> false
    }
    if (shown) SongVideoButtons(video = wanted, loading = loading, onChoose = session::show, modifier = modifier)
}

@Composable
internal fun SongVideoButtons(video: Boolean, loading: Boolean, onChoose: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            .padding(3.dp)
            .selectableGroup()
            .testTag("song_video_switch"),
    ) {
        SwitchPart(stringResource(R.string.ui_video_song), on = !video, loading = false) { onChoose(false) }
        SwitchPart(stringResource(R.string.ui_video_video), on = video, loading = video && loading) { onChoose(true) }
    }
}

@Composable
private fun SwitchPart(label: String, on: Boolean, loading: Boolean, onClick: () -> Unit) {
    val back by animateColorAsState(if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, label = "switch")
    val front = if (on) MaterialTheme.colorScheme.inverseOnSurface else MaterialTheme.colorScheme.onSurface
    val loadingText = stringResource(R.string.ui_video_loading)
    Row(
        Modifier
            .clip(CircleShape)
            .background(back)
            .selectable(selected = on, role = Role.Tab, onClick = onClick)
            .semantics { if (loading) stateDescription = loadingText }
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .animateContentSize(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) {
            CircularProgressIndicator(
                color = front,
                strokeWidth = 2.dp,
                modifier = Modifier.padding(end = 6.dp).size(14.dp).testTag("video_loading"),
            )
        }
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = front, maxLines = 1, softWrap = false)
    }
}

/**
 * As big as a video [ratio] (width : height) can be: [overhang] past both sides of the space it has,
 * but never taller than it. With [fill] it covers that space instead, and the rest must be clipped.
 */
internal fun Modifier.videoSize(overhang: Dp, fill: Boolean = false, ratio: () -> Float): Modifier = layout { measurable, constraints ->
    val (w, h) = videoFit(constraints.maxWidth + 2 * overhang.roundToPx(), constraints.maxHeight, ratio(), fill)
    val placeable = measurable.measure(Constraints.fixed(w, h))
    layout(w, h) { placeable.place(0, 0) }
}

internal fun videoFit(maxWidth: Int, maxHeight: Int, ratio: Float, fill: Boolean = false): Pair<Int, Int> {
    val byHeight = maxHeight * ratio
    val w = if (fill) maxOf(maxWidth.toFloat(), byHeight) else minOf(maxWidth.toFloat(), byHeight)
    return w.roundToInt().coerceAtLeast(1) to (w / ratio).roundToInt().coerceAtLeast(1)
}

/** The video sticks out on every side by the bars to cut off; what is around it must clip. */
internal fun Modifier.withoutBars(x: () -> Float, y: () -> Float): Modifier = layout { measurable, constraints ->
    val w = (constraints.maxWidth / (1f - 2 * x())).roundToInt()
    val h = (constraints.maxHeight / (1f - 2 * y())).roundToInt()
    val placeable = measurable.measure(Constraints.fixed(w, h))
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place((constraints.maxWidth - w) / 2, (constraints.maxHeight - h) / 2)
    }
}
