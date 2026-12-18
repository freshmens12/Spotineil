package com.spotineil.core.player.video

import com.spotineil.core.model.MusicVideo
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.PlaybackSource
import com.spotineil.core.model.VideoTimeline
import com.spotineil.core.player.PlaybackController
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the music video of the song now playing stands. */
sealed interface MusicVideoState {
    /** Nothing that could have a music video is playing. */
    data object None : MusicVideoState
    data object Searching : MusicVideoState

    /** This song has no music video. */
    data object NotFound : MusicVideoState

    /** There is one; the cover is showing. */
    data class Available(val video: MusicVideo) : MusicVideoState

    /** It was asked for and is being lined up with the song. */
    data class Preparing(val video: MusicVideo) : MusicVideoState

    /** It can play along with the song [mediaId]. */
    class Ready(val mediaId: String, val video: ReadyMusicVideo) : MusicVideoState

    /** The video's sound isn't the same recording, so its picture would be out of step. */
    data object OutOfStep : MusicVideoState

    /** It couldn't be loaded (e.g. no internet): asking again tries again. */
    data object Failed : MusicVideoState
}

/**
 * "Song" or "Video" on Now playing, shared by every player screen. It stays on "Video" for the next
 * songs, which show their cover when they have no video. Never touches how the music plays.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class MusicVideoSession @Inject constructor(
    private val playback: PlaybackController,
    private val videos: MusicVideos,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _wanted = MutableStateFlow(false)

    /** A Listen Party room's chosen mode while this phone is in that party: true = video, false = cover, null = not in the party screen. */
    private val _partyVideo = MutableStateFlow<Boolean?>(null)
    private val _asked = MutableStateFlow(false)
    private val attempt = MutableStateFlow(0)

    /** The video is ready but its first picture isn't on screen yet. */
    private val waitingForPicture = MutableStateFlow(false)

    /**
     * "Video" is chosen (whether or not this song has one) — by this phone, or by the Listen
     * Party room's host while the party screen is open ([setPartyVideo]).
     */
    val wanted: StateFlow<Boolean> = combine(_wanted, _partyVideo) { local, party -> party ?: local }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, false)

    /** "Video" was just chosen by hand: if it can't be shown, say why (see [answered]). */
    val asked: StateFlow<Boolean> = _asked

    /** Only looked up while a player screen is open. */
    val state: StateFlow<MusicVideoState> = combine(
        playback.state.map { s -> s.track?.media?.takeIf { s.source == PlaybackSource.Local && videos.canHaveVideo(it) } }
            // The length can arrive a moment after the song starts.
            .distinctUntilChangedBy { it?.mediaId to ((it?.durationMs ?: 0L) > 0L) },
        attempt,
    ) { media, _ -> media }
        .flatMapLatest { media -> if (media == null) flowOf(MusicVideoState.None) else follow(media) }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), MusicVideoState.None)

    /** "Video" is chosen and its picture is on the way (for the loading circle in its button). */
    val loading: StateFlow<Boolean> = combine(wanted, state, waitingForPicture) { wanted, state, waiting ->
        wanted && when (state) {
            MusicVideoState.Searching, is MusicVideoState.Preparing -> true
            is MusicVideoState.Ready -> waiting
            else -> false
        }
    }.stateIn(scope, SharingStarted.WhileSubscribed(), false)

    private fun follow(media: PlayableMedia): Flow<MusicVideoState> = channelFlow {
        send(MusicVideoState.Searching)
        val found = orFailed { videos.find(media)?.let { MusicVideoState.Available(it) } ?: MusicVideoState.NotFound }
        send(found)
        if (found !is MusicVideoState.Available) return@channelFlow

        val exact = ExactMatch(this, media, found.video)
        launch {
            // Get it ready quietly, unless the song is skipped right away.
            delay(GET_READY_AFTER_MS)
            if (videos.mayGetReady()) attempt { exact.get() }
        }
        // "Video" chosen locally or by the party's host: either way show it; turning both off
        // brings the cover back without forgetting anything that was lined up.
        wanted.collectLatest { want -> if (want) show(media, found.video, exact) else send(found) }
    }

    /**
     * Shows the video at once when its offset is known. Otherwise it starts at the song's own
     * position (offset 0) and is moved to the checked offset as soon as the sound check finds it:
     * the first picture no longer waits for the compare.
     */
    private suspend fun ProducerScope<MusicVideoState>.show(media: PlayableMedia, video: MusicVideo, exact: ExactMatch) {
        val saved = if (exact.isDone) null else videos.savedTimeline(media, video)
        if (!exact.isDone && saved == null) {
            send(MusicVideoState.Preparing(video))
            val stream = attempt { videos.stream(video.id) }.getOrElse {
                finish(media, orFailed { throw it })
                return
            }
            val ready = ReadyMusicVideo(video, stream, VideoTimeline.Same)
            waitingForPicture.value = true
            send(MusicVideoState.Ready(media.mediaId, ready))
            var quick = attempt { videos.quickTimeline(media, stream, position(media)) }.getOrNull()
            if (quick == null) quick = attempt { videos.quickTimeline(media, stream, position(media)) }.getOrNull()
            if (quick != null) ready.timeline = quick
            val whole = attempt { exact.get() }
            val result = when {
                whole.isSuccess -> {
                    val timeline = whole.getOrNull()
                    if (timeline != null) {
                        ready.timeline = timeline
                        MusicVideoState.Ready(media.mediaId, ready)
                    } else {
                        MusicVideoState.OutOfStep
                    }
                }
                // Couldn't check the rest (e.g. no internet): a checked part still fits, so keep
                // showing it. With no check at all, don't guess.
                quick != null -> MusicVideoState.Ready(media.mediaId, ready)
                else -> MusicVideoState.Failed
            }
            finish(media, result)
            return
        }
        val result = orFailed {
            val timeline = if (exact.isDone) {
                exact.get() ?: return@orFailed MusicVideoState.OutOfStep
            } else {
                saved ?: return@orFailed MusicVideoState.Failed
            }
            val ready = ReadyMusicVideo(video, videos.stream(video.id), timeline)
            waitingForPicture.value = true
            MusicVideoState.Ready(media.mediaId, ready)
        }
        finish(media, result)
    }

    private suspend fun ProducerScope<MusicVideoState>.finish(media: PlayableMedia, result: MusicVideoState) {
        if (result !is MusicVideoState.Ready) waitingForPicture.value = false
        send(result)
        if (result is MusicVideoState.Ready) {
            delay(NEXT_READY_AFTER_MS)
            if (videos.mayGetReady()) attempt { getNextReady() }
        }
    }

    /** So "Video" goes straight on when the next song starts. */
    private suspend fun getNextReady() {
        val next = playback.queue().upcoming.firstOrNull()?.media ?: return
        val video = videos.find(next) ?: return
        videos.timeline(next, videos.stream(video.id))
    }

    private suspend fun position(media: PlayableMedia): Long =
        withContext(Dispatchers.Main) { SongClock.now()?.takeIf { it.mediaId == media.mediaId }?.positionMs } ?: 0L

    /**
     * Lines up the whole song, once: getting ready early and asking for the video share the work,
     * and switching back to the song doesn't throw it away. A failure can be tried again.
     */
    private inner class ExactMatch(
        private val scope: CoroutineScope,
        private val media: PlayableMedia,
        private val video: MusicVideo,
    ) {
        private var job: Deferred<Result<VideoTimeline?>>? = null

        val isDone: Boolean
            @Synchronized get() = job?.let { it.isCompleted && !it.isCancelled && it.getCompleted().isSuccess } == true

        suspend fun get(): VideoTimeline? = start().await().getOrThrow()

        @Synchronized
        private fun start(): Deferred<Result<VideoTimeline?>> {
            val old = job
            if (old != null && !(old.isCompleted && (old.isCancelled || old.getCompleted().isFailure))) return old
            return scope.async {
                attempt { kotlinx.coroutines.withTimeout(EXACT_TIMEOUT_MS) { videos.timeline(media, videos.stream(video.id)) } }
            }.also { job = it }
        }
    }

    /** Runs [block] and keeps its failure. Being cancelled still stops everything. */
    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(coroutineScope { block() })
    } catch (e: TimeoutCancellationException) {
        // A lookup that ran out of time counts as "cancelled" too, but nobody cancelled this.
        Result.failure(IOException("It took too long", e))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    private suspend fun orFailed(block: suspend () -> MusicVideoState): MusicVideoState {
        val result = attempt(block)
        result.exceptionOrNull()?.let { android.util.Log.w("MWV", "music video preparation failed", it) }
        return result.getOrDefault(MusicVideoState.Failed)
    }

    /** Switches between the cover and the video. After a failure it tries again instead. */
    fun toggle() = show(if (state.value == MusicVideoState.Failed) true else !_wanted.value)

    fun show(video: Boolean) {
        if (video && state.value == MusicVideoState.Failed) attempt.value++
        _asked.value = video
        _wanted.value = video
    }

    /**
     * The Listen Party screen sets its room's mode here: true when the host chose Video (every
     * phone in the room shows the current song's video), false when the room is on Song (the
     * cover, whatever this phone's own preference is), null once the party screen closes —
     * the phone's own Song/Video choice then comes back untouched.
     */
    fun setPartyVideo(video: Boolean?) {
        val before = _partyVideo.value
        if (before == video) return
        _partyVideo.value = video
        // Turning the room to Video tries again after a failure, as show(true) does.
        if (video == true && before != true && state.value == MusicVideoState.Failed) attempt.value++
    }

    /** The video is showing, or the person was told why it isn't. */
    fun answered() {
        _asked.value = false
    }

    /** Whether the video should be visible now but its first picture hasn't arrived. */
    fun onWaitingForPicture(waiting: Boolean) {
        waitingForPicture.value = waiting
    }

    /** The video stopped playing because of an error: back to the cover. */
    fun onPlaybackFailed() {
        (state.value as? MusicVideoState.Ready)?.let { videos.forgetStream(it.video.video.id) }
        _asked.value = false
        _wanted.value = false
    }

    private companion object {
        const val GET_READY_AFTER_MS = 500L
        const val NEXT_READY_AFTER_MS = 1_500L

        /** The whole-soundtrack compare downloads both songs; cap it so a stuck download fails fast instead of hanging. */
        const val EXACT_TIMEOUT_MS = 90_000L
    }
}
