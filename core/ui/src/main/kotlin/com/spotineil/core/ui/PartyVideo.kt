package com.spotineil.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.spotineil.core.model.PlaybackState
import com.spotineil.core.player.video.MusicVideoState

/**
 * The Listen Party room's music video, as the party screen shows it while the host has the
 * room in Video mode. [showing] is true once the picture is really on screen; until then (or
 * when the song has no video) the party card keeps showing the cover.
 */
class PartyMusicVideo internal constructor(
    /** The video lined up with the room's current song, once it can play along. */
    val ready: MusicVideoState.Ready?,
    val player: MusicVideoPlayer,
    val state: MusicVideoState,
    /** Whether the video is wanted: the room's host chose Video (or the session is switching over). */
    val wanted: Boolean,
    /** Video is chosen and its picture is still on the way (for the switch's spinner). */
    val loading: Boolean,
    /** Tries again after the music video failed to load. */
    val retry: () -> Unit,
) {
    /** Its picture is on screen. */
    val showing: Boolean get() = ready != null && player.showing
}

/**
 * Remembers the Listen Party's music video for the room's Now Playing card. While the party
 * screen is open the room's mode decides what every phone shows: Video ([roomVideo] true)
 * or the cover (false); closing the party screen gives the phone its own Song/Video choice
 * back (`MusicVideoSession.setPartyVideo(null)`). Null when videos are off (previews, tests).
 */
@Composable
fun rememberPartyMusicVideo(roomVideo: Boolean): PartyMusicVideo? {
    if (!LocalMusicVideos.current) return null
    val viewModel = hiltViewModel<MusicVideoViewModel>()
    val session = viewModel.session
    LaunchedEffect(session, roomVideo) { session.setPartyVideo(roomVideo) }
    DisposableEffect(session) { onDispose { session.setPartyVideo(null) } }
    val state by session.state.collectAsStateWithLifecycle()
    val wanted by session.wanted.collectAsStateWithLifecycle()
    val loading by session.loading.collectAsStateWithLifecycle()
    val ready = (state as? MusicVideoState.Ready)?.takeIf { wanted }
    // Only plays while the app and the party screen are on screen.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(ready, lifecycle) {
        if (ready != null) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.player.use(ready) }
    }
    return PartyMusicVideo(ready, viewModel.player, state, wanted, loading, retry = { session.show(true) })
}

/**
 * The party video's picture inside the party card, filling the box the caller sized and
 * clipped (the player's black bars are cut off). Compose it as soon as [PartyMusicVideo.ready]
 * is not null: the player only reports a picture on screen once a view is attached to it.
 */
@Composable
fun PartyVideoPicture(video: PartyMusicVideo, modifier: Modifier = Modifier) {
    val bars = video.player.bars
    val cutX = animateFloatAsState(bars.x, tween(500), label = "party side bars")
    val cutY = animateFloatAsState(bars.y, tween(500), label = "party top bars")
    MusicVideoPicture(
        player = video.player,
        modifier = modifier,
        cutX = { cutX.value },
        cutY = { cutY.value },
    )
}

/**
 * The party's music video on the whole screen, turned sideways. The room's transport drives
 * it where the phone may control the room ([canControl]); guests without control still see
 * the play state, timeline and full-screen picture, with the transport disabled.
 */
@Composable
fun PartyFullScreenVideo(
    video: PartyMusicVideo,
    imageUrl: String?,
    playback: PlaybackState,
    canControl: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
) {
    FullScreenVideoFrame(
        imageUrl = imageUrl,
        hasVideo = video.ready != null,
        player = video.player,
        state = playback,
        onNext = onNext.takeIf { canControl },
        onPrevious = onPrevious.takeIf { canControl },
        onPlayPause = onPlayPause.takeIf { canControl },
        onSeek = onSeek.takeIf { canControl },
        onClose = onClose,
    )
}
