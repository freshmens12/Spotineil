package com.spotineil.core.player.local

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.spotineil.core.common.ApplicationScope
import com.spotineil.core.model.NowPlayingTrack
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.PlaybackRestrictions
import com.spotineil.core.model.PlaybackQueue
import com.spotineil.core.model.PlaybackSource
import com.spotineil.core.model.PlaybackState
import com.spotineil.core.model.QueueItem
import com.spotineil.core.model.RepeatMode
import com.spotineil.core.network.auth.Clock
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Client side of [LocalPlaybackService], via a Media3 [MediaController]. */
@Singleton
class LocalEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clock: Clock,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private var controller: MediaController? = null

    private companion object {
        const val HISTORY_LIMIT = 50
    }

    private val _state = MutableStateFlow<PlaybackState?>(null)
    val state: StateFlow<PlaybackState?> = _state.asStateFlow()
    /** True while the player is loading a new track after next/previous/seek. */
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    /** Mirrors the controller's item count; MediaController itself may only be touched on the main thread. */
    @Volatile private var mediaItemCount = 0
    val hasMedia: Boolean get() = mediaItemCount > 0

    /** Songs that already played in this queue, newest first (media ids, max [HISTORY_LIMIT]). */
    private val playedIds = ArrayDeque<String>()
    private var lastItemId: String? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(player)

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val id = mediaItem?.mediaId
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                // A new queue starts fresh.
                playedIds.clear()
                lastItemId = id
                return
            }
            val last = lastItemId
            if (last != null && last != id) {
                playedIds.remove(last)
                playedIds.addFirst(last)
                while (playedIds.size > HISTORY_LIMIT) playedIds.removeLast()
            }
            lastItemId = id
        }
    }

    private suspend fun controller(): MediaController = withContext(Dispatchers.Main) {
        controller?.let { return@withContext it }
        val token = SessionToken(context, ComponentName(context, LocalPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        val c = suspendCancellableCoroutine { cont ->
            future.addListener({
                runCatching { future.get() }
                    .onSuccess { cont.resume(it) }
                    .onFailure { cont.resumeWithException(it) }
            }, ContextCompat.getMainExecutor(context))
            cont.invokeOnCancellation { future.cancel(true) }
        }
        c.addListener(listener)
        controller = c
        c
    }

    suspend fun play(items: List<PlayableMedia>, startIndex: Int, startPositionMs: Long = 0L) = withContext(Dispatchers.Main) {
        _isLoading.value = true
        val c = controller()
        c.setMediaItems(items.map { it.toMediaItem() }, startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)), startPositionMs.coerceAtLeast(0L))
        c.prepare()
        c.play()
    }

    /**
     * Put a saved queue back, ready at the spot it left off, but paused. Used on a cold start:
     * opening the app must never start music on its own.
     */
    suspend fun restore(items: List<PlayableMedia>, startIndex: Int, startPositionMs: Long) =
        withContext(Dispatchers.Main) {
            if (items.isEmpty()) return@withContext
            val c = controller()
            c.setMediaItems(
                items.map { it.toMediaItem() },
                startIndex.coerceIn(0, items.size - 1),
                startPositionMs.coerceAtLeast(0L),
            )
            c.playWhenReady = false
            c.prepare()
        }

    suspend fun togglePlayPause() = withContext(Dispatchers.Main) {
        val c = controller()
        if (c.playWhenReady) {
            c.pause()
        } else {
            // A restored song whose stream failed while paused stays idle: a manual Play must
            // prepare it again (and the skip listener may move on if it still cannot load).
            if (c.playbackState == Player.STATE_IDLE && c.mediaItemCount > 0) c.prepare()
            c.play()
        }
    }

    suspend fun pause() = withContext(Dispatchers.Main) { controller?.pause(); Unit }

    /** Stops playback and goes idle (used when the panel bans this device/account). */
    suspend fun stop() = withContext(Dispatchers.Main) { controller()?.stop(); Unit }

    /** Volume of the on-device player, 0..1 (used for the sleep timer fade-out). */
    suspend fun setVolume(volume: Float) = withContext(Dispatchers.Main) { controller?.volume = volume.coerceIn(0f, 1f); Unit }
    // Skipping and seeking show the spinner on the play button until the new song (or music
    // video) is ready, whether or not it is playing.
    suspend fun next() = withContext(Dispatchers.Main) {
        _isLoading.value = true
        controller().seekToNext()
    }
    suspend fun previous() = withContext(Dispatchers.Main) {
        _isLoading.value = true
        controller().seekToPrevious()
    }
    suspend fun seekTo(ms: Long) = withContext(Dispatchers.Main) {
        _isLoading.value = true
        controller().seekTo(ms)
    }

    /** Voice control: the speed of the song now playing, applied by the service's audio effects. */
    suspend fun setVoiceSpeed(speed: Float) = withContext(Dispatchers.Main) {
        val args = Bundle().apply { putFloat(EXTRA_VOICE_SPEED, speed.coerceIn(0.25f, 3f)) }
        runCatching { controller().sendCustomCommand(SessionCommand(ACTION_VOICE_SPEED, Bundle.EMPTY), args) }
        Unit
    }
    suspend fun toggleShuffle() = withContext(Dispatchers.Main) {
        val c = controller(); c.shuffleModeEnabled = !c.shuffleModeEnabled
    }
    suspend fun cycleRepeat() = withContext(Dispatchers.Main) {
        val c = controller()
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    suspend fun queue(): PlaybackQueue = withContext(Dispatchers.Main) {
        val c = controller()
        val current = c.currentMediaItemIndex
        val items = (0 until c.mediaItemCount).map { i ->
            val item = c.getMediaItemAt(i)
            QueueItem(
                key = "$i:${item.mediaId}",
                uri = item.mediaId,
                name = item.mediaMetadata.title?.toString().orEmpty(),
                artists = item.mediaMetadata.artist?.toString().orEmpty(),
                imageUrl = item.mediaMetadata.artworkUri?.toString(),
                media = item.toPlayableMedia(),
            )
        }
        val history = historyIndices(playedIds.toList(), items.map { it.uri }, current)
            .mapNotNull { items.getOrNull(it) }
        PlaybackQueue(
            current = items.getOrNull(current),
            upcoming = if (current + 1 < items.size) items.subList(current + 1, items.size) else emptyList(),
            isReorderable = true,
            history = history,
        )
    }

    /**
     * Jumps back to a song that already played: [historyIndex] is within `history` (newest first).
     * The song left behind goes back on top of the history through the service's transition callback.
     */
    suspend fun playHistoryItem(historyIndex: Int): Boolean = withContext(Dispatchers.Main) {
        val c = controller()
        val id = playedIds.getOrNull(historyIndex) ?: return@withContext false
        val mediaIds = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
        val at = historyIndices(listOf(id), mediaIds, c.currentMediaItemIndex).firstOrNull()
            ?: return@withContext false
        c.seekTo(at, 0L)
        c.play()
        true
    }

    /** [from]/[to] are indices within the upcoming list. */
    suspend fun moveUpcoming(from: Int, to: Int) = withContext(Dispatchers.Main) {
        val c = controller()
        val base = c.currentMediaItemIndex + 1
        c.moveMediaItem(base + from, base + to)
    }

    suspend fun addToQueue(uri: String) = withContext(Dispatchers.Main) {
        val c = controller()
        val id = uri.substringAfter("ytmusic:video:", uri)
        val item = PlayableMedia(
            mediaId = "innertube:$id",
            uri = uri,
            title = id,
            artist = "YouTube Music",
        ).toMediaItem()
        c.addMediaItem(item)
    }

    suspend fun insertNext(items: List<PlayableMedia>) = withContext(Dispatchers.Main) {
        val c = controller()
        c.addMediaItems((c.currentMediaItemIndex + 1).coerceAtMost(c.mediaItemCount), items.map { it.toMediaItem() })
    }

    suspend fun append(items: List<PlayableMedia>) = withContext(Dispatchers.Main) {
        controller().addMediaItems(items.map { it.toMediaItem() })
    }

    /** [index] is within the upcoming list. */
    suspend fun removeUpcoming(index: Int) = withContext(Dispatchers.Main) {
        val c = controller()
        val at = c.currentMediaItemIndex + 1 + index
        if (at in 0 until c.mediaItemCount) c.removeMediaItem(at)
    }

    suspend fun setUpNext(items: List<PlayableMedia>) = withContext(Dispatchers.Main) {
        val c = controller()
        val next = c.currentMediaItemIndex + 1
        if (next < c.mediaItemCount) c.removeMediaItems(next, c.mediaItemCount)
        c.addMediaItems(items.map { it.toMediaItem() })
    }

    private fun publish(player: Player) {
        mediaItemCount = player.mediaItemCount
        val item = player.currentMediaItem
        if (item == null) {
            _state.value = null
            return
        }
        val md = item.mediaMetadata
        val extras = md.extras
        val isLive = extras?.getBoolean(EXTRA_IS_LIVE) == true || player.isCurrentMediaItemLive
        val isEpisode = extras?.getBoolean(EXTRA_IS_EPISODE) == true
        val mediaDuration = player.duration.takeIf { it > 0 } ?: 0L
        val media = PlayableMedia(
            mediaId = item.mediaId,
            uri = (item.localConfiguration?.uri ?: item.requestMetadata.mediaUri)?.toString().orEmpty(),
            title = md.title?.toString().orEmpty(),
            artist = md.artist?.toString().orEmpty(),
            album = md.albumTitle?.toString(),
            artworkUrl = md.artworkUri?.toString(),
            isLive = isLive,
            durationMs = extras?.getLong(EXTRA_DURATION_MS)?.takeIf { it > 0 } ?: mediaDuration,
            isPreview = extras?.getBoolean(EXTRA_IS_PREVIEW) == true,
            isEpisode = isEpisode,
            podcastFeedUrl = extras?.getString(EXTRA_PODCAST_FEED),
        )
        _state.value = PlaybackState(
            source = PlaybackSource.Local,
            track = NowPlayingTrack(
                uri = item.mediaId,
                name = md.title?.toString().orEmpty(),
                artists = md.artist?.toString().orEmpty(),
                artistUri = null,
                album = md.albumTitle?.toString().orEmpty(),
                albumUri = null,
                durationMs = if (isLive) 0L else mediaDuration,
                imageUrl = md.artworkUri?.toString(),
                // Lyrics lookup skips "episodes"; live radio has no per-song metadata to match.
                isEpisode = isLive || isEpisode,
                media = media,
            ),
            restrictions = PlaybackRestrictions(
                canSkipNext = player.hasNextMediaItem() || !isLive,
                canSkipPrevious = !isLive || player.hasPreviousMediaItem(),
                canSeek = !isLive,
                canToggleShuffle = !isLive,
                canRepeat = !isLive,
            ),
            isPlaying = player.isPlaying,
            isBuffering = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING,
            // The spinner shows while a song or video is really being loaded: either we just
            // asked for one, or the player itself is still fetching. Reading the player's own
            // state is what keeps it from sticking once the track is ready.
            isLoading = (_isLoading.value || player.playbackState == Player.STATE_BUFFERING) && !player.isPlaying,
            positionMs = player.currentPosition,
            positionTimestamp = clock.now(),
            shuffle = player.shuffleModeEnabled,
            repeat = when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.All
                Player.REPEAT_MODE_ONE -> RepeatMode.One
                else -> RepeatMode.Off
            },
            deviceName = null,
        )
        // Drop the "we asked for a track" flag as soon as the player settles: the song is ready,
        // it finished, or it failed. Waiting only for isPlaying left the spinner stuck forever
        // when the song was paused or could not be loaded at all.
        val settled = player.isPlaying ||
            player.playbackState == Player.STATE_READY ||
            player.playbackState == Player.STATE_IDLE ||
            player.playbackState == Player.STATE_ENDED
        if (settled) _isLoading.value = false

    }
}

/**
 * Maps history ids (newest first) to timeline indices. When a song appears more than once, the
 * copy with the highest index below the current one is picked. Ids no longer in the queue are
 * skipped.
 */
internal fun historyIndices(ids: List<String>, mediaIds: List<String>, currentIndex: Int): List<Int> {
    val limit = (currentIndex - 1).coerceAtMost(mediaIds.size - 1)
    if (limit < 0) return emptyList()
    return ids.mapNotNull { id -> (limit downTo 0).firstOrNull { mediaIds[it] == id } }
}

/** The [PlayableMedia] a queued item was made from (as far as the controller can see it). */
internal fun androidx.media3.common.MediaItem.toPlayableMedia(): PlayableMedia {
    val md = mediaMetadata
    val extras = md.extras
    return PlayableMedia(
        mediaId = mediaId,
        uri = (localConfiguration?.uri ?: requestMetadata.mediaUri)?.toString().orEmpty(),
        title = md.title?.toString().orEmpty(),
        artist = md.artist?.toString().orEmpty(),
        album = md.albumTitle?.toString(),
        artworkUrl = md.artworkUri?.toString(),
        isLive = extras?.getBoolean(EXTRA_IS_LIVE) == true,
        durationMs = extras?.getLong(EXTRA_DURATION_MS) ?: 0L,
        isPreview = extras?.getBoolean(EXTRA_IS_PREVIEW) == true,
        isEpisode = extras?.getBoolean(EXTRA_IS_EPISODE) == true,
        podcastFeedUrl = extras?.getString(EXTRA_PODCAST_FEED),
    )
}

