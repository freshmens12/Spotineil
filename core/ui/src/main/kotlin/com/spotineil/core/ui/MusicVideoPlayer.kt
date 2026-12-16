package com.spotineil.core.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Uri
import android.os.SystemClock
import android.view.TextureView
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.spotineil.core.data.innertube.ResolvedYouTubeVideo
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.model.VideoSize
import com.spotineil.core.player.video.Bars
import com.spotineil.core.player.video.BlackBars
import com.spotineil.core.player.video.MusicVideoSession
import com.spotineil.core.player.video.MusicVideoState
import com.spotineil.core.player.video.MusicVideos
import com.spotineil.core.player.video.ReadyMusicVideo
import com.spotineil.core.player.video.SmoothClock
import com.spotineil.core.player.video.SmoothWatch
import com.spotineil.core.player.video.SongClock
import com.spotineil.core.player.video.SongFollower
import com.spotineil.core.player.video.VideoPictureDataSourceFactory
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The sizes to watch in, best first: sharp on Wi-Fi, lighter on mobile data, small with Data saver. */
internal fun watchSizes(sizes: List<VideoSize>, limit: Int): List<VideoSize> {
    val each = sizes.groupBy { it.quality }.values.map { same -> same.maxBy { it.width.toLong() * it.height } }.sortedByDescending { it.quality }
    return each.filter { it.quality <= limit }.ifEmpty { each.takeLast(1) }
        // Smaller than this looks worse than a few skipped pictures.
        .let { fits -> fits.filter { it.quality >= SMALLEST_QUALITY }.ifEmpty { fits.take(1) } }
}

private const val SMALLEST_QUALITY = 360

/**
 * Sizes to actually play, best first. When the extractor also gave the picture as one direct
 * file (see [ResolvedYouTubeVideo.directVideo]) and it fits the limit, it plays first: a plain
 * file download cannot be stopped by SABR attestation the way a SABR session can. The SABR
 * sizes follow, for stepping down when it isn't smooth.
 */
internal fun playbackSizes(stream: ResolvedYouTubeVideo, limit: Int): List<VideoSize> {
    val watched = watchSizes(stream.sizes, limit)
    val direct = stream.directVideo
        ?.let { VideoSize(it.width, it.height, it.mimeType, it.bytes) }
        ?.takeIf { it.quality <= limit }
        ?: return watched
    return listOf(direct) + watched.filter { it.width != direct.width || it.height != direct.height }
}

/**
 * The one picture of the music video, for every place that shows it. The small video and full screen
 * share it, so going from one to the other (or turning the phone) doesn't load anything again.
 *
 * It has no sound and only ever follows the song. It exists while something on screen uses it, so
 * nothing is downloaded in the background. Main thread only.
 */
@OptIn(UnstableApi::class)
@Singleton
class MusicVideoPlayer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val videos: MusicVideos,
    private val session: MusicVideoSession,
) {
    private val scope = MainScope()
    private var users = 0
    private var video: ReadyMusicVideo? = null
    private var job: Job? = null
    private var ending: Job? = null
    private var player: ExoPlayer? = null

    /** Where it can be shown; the newest one gets the picture. */
    private val views = ArrayList<TextureView>()

    /**
     * Where the mirror can be shown (the small left square in Immersive landscape; the large
     * background uses the main player so it stays sharp). It is a second,
     * smallest-size player opened lazily while a mirror view exists, synced to the main picture's
     * own position and speed in [follow] — one decoder cannot feed two views at full frame rate
     * (they would steal each other's frames, which looks like a slideshow on the loser).
     */
    private val mirrorViews = ArrayList<TextureView>()
    private var activePlaying: Playing? = null
    private var currentMediaId: String? = null
    private var currentVideo: ReadyMusicVideo? = null
    private var currentEnd = 0L
    private var currentSizes: List<VideoSize> = emptyList()

    /** What the phone (not the internet) turned out to manage, until the app is closed. */
    private var phoneLimit = Int.MAX_VALUE

    /** What the internet managed, and since when: it can be better again later (or another network). */
    private var internetLimit = Int.MAX_VALUE
    private var internetLimitAt = 0L

    /** There is something to see: not before it loads, nor where the song goes on past its start or end. */
    var showing by mutableStateOf(false)
        private set

    /** Like any video: the screen doesn't turn off while it is showing and the music plays. */
    var watching by mutableStateOf(false)
        private set

    /** Width divided by height, with its black bars. */
    var ratio by mutableFloatStateOf(16f / 9f)
        private set

    /** Its black bars now, and those that are there all the time. */
    var bars by mutableStateOf(Bars())
        private set
    var steadyBars by mutableStateOf(Bars())
        private set

    /** Plays [ready] for as long as at least one caller is in here. */
    suspend fun use(ready: MusicVideoState.Ready) {
        users++
        ending?.cancel()
        if (video !== ready.video || job?.isActive != true) {
            job?.cancel()
            video = ready.video
            job = scope.launch { run(ready.mediaId, ready.video) }
        }
        try {
            awaitCancellation()
        } finally {
            users--
            if (users == 0) {
                // Not at once: going to full screen can leave the small one first.
                ending = scope.launch {
                    delay(KEEP_MS)
                    job?.cancel()
                    video = null
                }
            }
        }
    }

    fun show(view: TextureView) {
        views += view
        player?.setVideoTextureView(view)
    }

    fun hide(view: TextureView) {
        views -= view
        val next = views.lastOrNull()
        if (next != null) player?.setVideoTextureView(next) else player?.clearVideoTextureView(view)
    }

    /** Shows this view on the mirror (the small landscape square), opening it at the smallest size if needed. */
    fun showMirror(view: TextureView) {
        mirrorViews += view
        val playing = activePlaying ?: return
        val mirror = playing.mirror ?: openMirror(playing) ?: return
        mirror.player.setVideoTextureView(view)
    }

    fun hideMirror(view: TextureView) {
        mirrorViews -= view
        val playing = activePlaying
        val mirror = playing?.mirror ?: return
        val next = mirrorViews.lastOrNull()
        if (next != null) {
            mirror.player.setVideoTextureView(next)
        } else {
            mirror.player.clearVideoTextureView(view)
            mirror.player.release()
            playing.mirror = null
        }
    }

    /**
     * Opens the mirror at the smallest available size, where the main picture is now (the song
     * clock would sit seconds behind it after a jump, which aims ahead on purpose).
     */
    private fun openMirror(playing: Playing): Opened? {
        val mediaId = currentMediaId ?: return null
        val ready = currentVideo ?: return null
        val size = currentSizes.lastOrNull() ?: return null
        val main = playing.opened.player
        val atMain = if (main.playbackState == Player.STATE_READY) main.currentPosition else null
        return open(mediaId, ready, size, currentEnd, startAtMs = atMain).also { opened ->
            playing.mirror = opened
            mirrorViews.lastOrNull()?.let(opened.player::setVideoTextureView)
        }
    }

    private suspend fun run(mediaId: String, video: ReadyMusicVideo) {
        val finder = videos.blackBars(video.video.id)
        val all = playbackSizes(video.stream, minOf(networkLimit(), phoneLimit))
        var at = 0
        val end = (video.stream.durationMs - END_MARGIN_MS).coerceAtLeast(0L)
        val playing = Playing(open(mediaId, video, all[at], end))
        activePlaying = playing
        currentMediaId = mediaId
        currentVideo = video
        currentEnd = end
        currentSizes = all
        if (mirrorViews.isNotEmpty()) openMirror(playing)
        showing = false
        ratio = all[at].width.toFloat() / all[at].height
        bars = finder.bars
        steadyBars = finder.steady
        var reopened = false
        try {
            coroutineScope {
                val barsJob = launch { watchBars(playing, finder) }
                while (true) {
                    putOnScreen(playing.opened)
                    val rough = follow(playing, mediaId, video, end, canBeSmaller = at < all.lastIndex)
                    if (rough == null) {
                        // follow ended: a playback error gets one fresh-stream reopen (expired
                        // URLs are the usual cause); only then is it a real failure.
                        if (playing.opened.error == null) break
                        if (reopened || !reopenFresh(playing, mediaId, video, end, at)) {
                            failPlayback()
                            break
                        }
                        reopened = true
                        continue
                    }
                    // Get the smaller one ready first: the picture only stands still for a moment.
                    val smaller = open(mediaId, video, all[at + 1], end, aheadMs = SWAP_AHEAD_MS)
                    try {
                        val giveUp = SystemClock.elapsedRealtime() + SWAP_WAIT_MS
                        follow(playing, mediaId, video, end, canBeSmaller = false) {
                            val now = SongClock.now()?.takeIf { it.mediaId == mediaId }?.let { video.timeline.videoTime(it.positionMs) }
                            // When the music is (almost) where the smaller one starts.
                            val due = now == null || now >= smaller.player.currentPosition - SWAP_EARLY_MS
                            smaller.error != null || SystemClock.elapsedRealtime() > giveUp ||
                                (smaller.player.playbackState == Player.STATE_READY && due)
                        }
                    } catch (t: Throwable) {
                        smaller.player.release()
                        throw t
                    }
                    if (playing.opened.error != null || smaller.player.playbackState != Player.STATE_READY) {
                        smaller.player.release()
                        if (playing.opened.error != null) {
                            if (reopened || !reopenFresh(playing, mediaId, video, end, at)) {
                                failPlayback()
                                break
                            }
                            reopened = true
                            continue
                        }
                        at = all.lastIndex // it didn't load: stay with this one
                        continue
                    }
                    playing.opened.player.release()
                    playing.opened = smaller
                    at++
                    if (rough == Rough.Phone) {
                        phoneLimit = minOf(phoneLimit, all[at].quality)
                    } else {
                        internetLimit = all[at].quality
                        internetLimitAt = SystemClock.elapsedRealtime()
                    }
                }
                barsJob.cancel()
            }
        } finally {
            if (player === playing.opened.player) player = null
            playing.opened.player.release()
            playing.mirror?.player?.release()
            playing.mirror = null
            if (activePlaying === playing) activePlaying = null
            if (this.video === video || this.video == null) {
                showing = false
                watching = false
                session.onWaitingForPicture(false)
            }
        }
    }

    private suspend fun networkLimit(): Int {
        val most = when {
            settings.settings.first().dataSaver -> 480
            context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered != false -> 720
            else -> 1080
        }
        val slow = internetLimit.takeIf { SystemClock.elapsedRealtime() - internetLimitAt < REMEMBER_INTERNET_MS }
        return minOf(most, slow ?: most)
    }

    private enum class Rough { Phone, Internet }

    private class Playing(var opened: Opened) {
        /** The background mirror player (smallest size), opened lazily while a mirror view exists. */
        var mirror: Opened? = null
        var mirrorReopens = 0
    }

    private class Opened(val player: ExoPlayer) {
        /** Its first picture is on screen. */
        var firstPicture = false
        var error: PlaybackException? = null
    }

    private fun putOnScreen(opened: Opened) {
        player = opened.player
        views.lastOrNull()?.let(opened.player::setVideoTextureView)
    }

    /** The one failure message, after retries are already exhausted. */
    private fun failPlayback() {
        session.onPlaybackFailed()
        Toast.makeText(context, R.string.ui_video_failed, Toast.LENGTH_SHORT).show()
    }

    /**
     * Reopens the video (and the mirror, if any) on freshly resolved stream URLs, at the current
     * song position. Expired SABR URLs are the usual cause of a mid-song playback error, so one
     * fresh reopen usually plays straight on. False when even resolving fresh failed.
     */
    private suspend fun reopenFresh(playing: Playing, mediaId: String, video: ReadyMusicVideo, end: Long, at: Int): Boolean {
        return try {
            videos.forgetStream(video.video.id)
            val fresh = videos.stream(video.video.id, forceRefresh = true)
            val ready = ReadyMusicVideo(video.video, fresh, video.timeline)
            val freshAll = playbackSizes(fresh, minOf(networkLimit(), phoneLimit))
            val size = freshAll.getOrElse(at) { freshAll.last() }
            val opened = open(mediaId, ready, size, end)
            playing.opened.player.release()
            playing.opened = opened
            ratio = size.width.toFloat() / size.height
            currentVideo = ready
            currentSizes = freshAll
            playing.mirror?.player?.release()
            playing.mirror = null
            if (mirrorViews.isNotEmpty()) openMirror(playing)
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("MWV", "music video reopen failed", e)
            false
        }
    }

    private fun open(mediaId: String, video: ReadyMusicVideo, size: VideoSize, end: Long, aheadMs: Long = 0L, startAtMs: Long? = null): Opened {
        val song = SongClock.now()?.takeIf { it.mediaId == mediaId }
        val start = ((startAtMs ?: song?.let { video.timeline.videoTime(it.positionMs) } ?: 0L) + aheadMs).coerceIn(0L, end)
        val p = ExoPlayer.Builder(context)
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(10_000, 25_000, 500, 1_000).build())
            .build()
        val opened = Opened(p)
        p.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() { opened.firstPicture = true }
            override fun onPlayerError(error: PlaybackException) { opened.error = error }
        })
        // The sound is always the song's own.
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
        val direct = video.stream.directVideo
        val source = if (direct != null && size.width == direct.width && size.height == direct.height) {
            // The picture as one direct file: plain progressive HTTP (range seeks included),
            // no SABR session for attestation to stop.
            val http = DefaultHttpDataSource.Factory()
                .setDefaultRequestProperties(direct.headers)
                .setAllowCrossProtocolRedirects(true)
            ProgressiveMediaSource.Factory(http).createMediaSource(MediaItem.fromUri(Uri.parse(direct.url)))
        } else {
            ProgressiveMediaSource.Factory(VideoPictureDataSourceFactory(video.stream, size, start))
                .createMediaSource(MediaItem.fromUri(Uri.parse("musicvideo://${video.video.id}/${size.height}")))
        }
        p.setMediaSource(source, start)
        p.prepare()
        return opened
    }

    /**
     * Keeps the picture in step with the song. Returns why a smaller size would be smoother, or null
     * when the video can't be played any more (or [until] says it's time).
     */
    private suspend fun follow(
        playing: Playing,
        mediaId: String,
        video: ReadyMusicVideo,
        end: Long,
        canBeSmaller: Boolean,
        until: () -> Boolean = { false },
    ): Rough? {
        val opened = playing.opened
        val p = opened.player
        val clock = SmoothClock()
        val follower = SongFollower()
        val watch = SmoothWatch()
        var seekAt = 0L // when the last jump started (0 = it has landed)
        var mirrorSeekAt = 0L // when the background mirror last jumped (keeps seeks apart)
        var jumpTime = FIRST_JUMP_MS // how long a jump takes here: aim that far ahead
        var landed = false
        var moving = false // it played normally at the last check
        while (!until()) {
            opened.error?.let { error ->
                // Not the failure message yet: the caller reopens once on fresh stream URLs
                // (expired ones are the usual cause) and only gives up after that fails too.
                android.util.Log.w("MWV", "music video playback error (${error.errorCodeName})", error)
                return null
            }
            val now = SystemClock.elapsedRealtime()
            val song = SongClock.now()?.takeIf { it.mediaId == mediaId }
            val position = song?.let { clock.update(now, it.positionMs, it.speed, it.isPlaying) }
            val target = position?.let { video.timeline.videoTime(it) }
            if (song == null || target == null || target < 0 || target > end) {
                p.playWhenReady = false
                playing.mirror?.player?.playWhenReady = false
                moving = false
                report(false, opened, playing = false)
                delay(CHECK_MS)
                continue
            }
            report(true, opened, song.isPlaying)
            var hold = false
            val off = target - p.currentPosition
            if (p.playbackState == Player.STATE_READY) {
                if (seekAt > 0 || !landed) {
                    if (seekAt > 0) jumpTime = (jumpTime + (now - seekAt)) / 2
                    seekAt = 0
                    landed = true
                    follower.onLanded(now)
                    watch.restart()
                }
                watch.onPlaying()
                if (!song.isPlaying) {
                    // Paused: show exactly the picture of this moment.
                    if (abs(off) > PAUSED_JUMP_MS) {
                        p.seekTo(target)
                        seekAt = now
                    }
                    watch.restart()
                    moving = false
                } else {
                    when (val step = follower.next(now, off)) {
                        SongFollower.Step.Hold -> hold = true
                        SongFollower.Step.Jump -> {
                            // Aim a little too far on purpose: waiting is easy, landing behind means another jump.
                            val ahead = ((jumpTime * 1.25f + JUMP_MARGIN_MS) * song.speed).toLong().coerceAtMost(MAX_JUMP_AHEAD_MS)
                            p.seekTo((target + ahead).coerceAtMost(end))
                            seekAt = now
                        }
                        is SongFollower.Step.Play -> {
                            val speed = song.speed * step.speed
                            if (abs(speed - p.playbackParameters.speed) > 0.005f) p.setPlaybackSpeed(speed)
                        }
                    }
                    if (hold || seekAt > 0) watch.restart()
                    moving = !hold && seekAt == 0L
                    val counters = p.videoDecoderCounters
                    if (moving && counters != null) {
                        counters.ensureUpdated()
                        if (watch.skipsTooMany(now, counters.renderedOutputBufferCount, counters.droppedBufferCount) && canBeSmaller) return Rough.Phone
                    }
                }
            } else if (p.playbackState == Player.STATE_ENDED || abs(off) > LOST_MS) {
                // The song was moved while the video was still loading another part.
                moving = false
                watch.onPlaying()
                if (seekAt == 0L || now - seekAt > LOST_RETRY_MS) {
                    p.seekTo(target)
                    seekAt = now
                }
            } else if (!song.isPlaying) {
                // Loading while paused: nobody is waiting for it.
                moving = false
                watch.onPlaying()
            } else {
                if (moving) {
                    // It ran out of video, though nothing jumped.
                    moving = false
                    watch.onStopped(now)
                    watch.restart()
                }
                if (watch.isLoadingTooSlow(now) && canBeSmaller) return Rough.Internet
            }
            p.playWhenReady = song.isPlaying && !hold
            // The background mirror follows the main picture itself — its position and speed —
            // not the song clock: after a jump the main picture aims ahead of the song on
            // purpose, so the clock would leave the background seconds behind. It only seeks
            // when both players are ready (seeking a buffering player just restarts its load),
            // and at most once per grace period. When the main picture pauses or buffers, the
            // background holds its frame with it.
            playing.mirror?.let { mirror ->
                val mirrorError = mirror.error
                if (mirrorError != null) {
                    // A dead mirror only costs the background: reopen it a couple of times, then
                    // leave it (the square keeps playing; the background view just goes dark).
                    android.util.Log.w("MWV", "music video mirror error (${mirrorError.errorCodeName})", mirrorError)
                    mirror.player.release()
                    playing.mirror = null
                    if (playing.mirrorReopens < 2 && mirrorViews.isNotEmpty()) {
                        playing.mirrorReopens++
                        mirrorSeekAt = 0L
                        openMirror(playing)?.player?.also { reopened ->
                            reopened.playWhenReady = p.playWhenReady && p.playbackState == Player.STATE_READY
                            reopened.setPlaybackSpeed(p.playbackParameters.speed)
                        }
                    }
                } else {
                    val mp = mirror.player
                    val mainReady = p.playbackState == Player.STATE_READY
                    mp.playWhenReady = p.playWhenReady && mainReady
                    val mainSpeed = p.playbackParameters.speed
                    if (abs(mainSpeed - mp.playbackParameters.speed) > 0.005f) mp.setPlaybackSpeed(mainSpeed)
                    if (mainReady && mp.playbackState == Player.STATE_READY &&
                        now - mirrorSeekAt >= MIRROR_SEEK_GRACE_MS &&
                        abs(p.currentPosition - mp.currentPosition) > MIRROR_SEEK_MS
                    ) {
                        mp.seekTo(p.currentPosition.coerceIn(0L, end))
                        mirrorSeekAt = now
                    }
                }
            }
            // Let go again right on time, not up to a whole check too late.
            delay(if (hold) (-off / song.speed).toLong().coerceIn(MIN_CHECK_MS, CHECK_MS) else CHECK_MS)
        }
        return null
    }

    private fun report(should: Boolean, opened: Opened, playing: Boolean) {
        // A smaller size that takes over: the last picture of the old one stays until then.
        showing = should && (opened.firstPicture || showing)
        watching = showing && playing
        session.onWaitingForPicture(should && !showing)
    }

    /** Looks at small copies of the picture: often while it has black bars (they can change), else now and then. */
    private suspend fun watchBars(playing: Playing, finder: BlackBars) {
        val bitmap = Bitmap.createBitmap(BARS_SIZE, BARS_SIZE, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(BARS_SIZE * BARS_SIZE)
        var looks = 0
        var cost = 0L
        while (true) {
            val pause = if (looks < BARS_FIRST_LOOKS || finder.bars != Bars()) BARS_LOOK_MS else BARS_CHECK_MS
            // Copying the picture stops the screen for a moment: never more than a small part of the time.
            delay(maxOf(pause, cost * BARS_COST_SHARE))
            val view = views.lastOrNull() ?: continue
            // Not while paused or loading: that would be the same picture again and again.
            if (!showing || !playing.opened.player.isPlaying || !view.isAvailable || view.width == 0) continue
            looks++
            val before = SystemClock.elapsedRealtime()
            view.getBitmap(bitmap)
            cost = (cost + SystemClock.elapsedRealtime() - before) / 2
            withContext(Dispatchers.Default) {
                bitmap.getPixels(pixels, 0, BARS_SIZE, 0, 0, BARS_SIZE, BARS_SIZE)
                finder.add(pixels, BARS_SIZE, BARS_SIZE)
            }
            bars = finder.bars
            steadyBars = finder.steady
        }
    }

    private companion object {
        const val KEEP_MS = 800L
        const val REMEMBER_INTERNET_MS = 10L * 60 * 1000
        const val BARS_SIZE = 240
        const val BARS_FIRST_LOOKS = 40
        const val BARS_LOOK_MS = 250L
        const val BARS_CHECK_MS = 1_000L
        const val BARS_COST_SHARE = 40L
        const val CHECK_MS = 200L
        const val MIN_CHECK_MS = 20L
        const val END_MARGIN_MS = 300L
        const val PAUSED_JUMP_MS = 120L
        const val JUMP_MARGIN_MS = 150L
        const val FIRST_JUMP_MS = 500L
        const val MAX_JUMP_AHEAD_MS = 4_000L
        const val LOST_MS = 15_000L
        const val MIRROR_SEEK_MS = 400L
        const val MIRROR_SEEK_GRACE_MS = 1_500L
        const val LOST_RETRY_MS = 5_000L
        const val SWAP_AHEAD_MS = 2_500L
        const val SWAP_WAIT_MS = 10_000L
        const val SWAP_EARLY_MS = 300L
    }
}
