package com.spotineil.core.player

import android.content.Context
import com.spotineil.core.model.Device
import com.spotineil.core.model.LocalTrack
import com.spotineil.core.model.PlaybackQueue
import com.spotineil.core.model.PlaybackState
import com.spotineil.core.model.RemoteConnectionState
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What to play from the Spotify catalog.
 * - [contextUri] + [index]: start a playlist/album/artist/collection at a track.
 * - [contextUri] alone: play the whole context.
 * - [uri] alone: play a single track/episode.
 */
data class PlayRequest(
    val uri: String? = null,
    val contextUri: String? = null,
    val index: Int? = null,
    val shuffle: Boolean? = null,
)

sealed interface PlayerEvent {
    /** Spotify Free: the requested on-demand action isn't available. Never bypassed. */
    data object PremiumRequired : PlayerEvent
    data object NoActiveDevice : PlayerEvent
    data object SpotifyNotInstalled : PlayerEvent
    data object SpotifyNotLoggedIn : PlayerEvent
    data class Error(val message: String?) : PlayerEvent
}

sealed interface SleepTimerOption {
    data class Minutes(val minutes: Int) : SleepTimerOption
    data object EndOfTrack : SleepTimerOption
    data object EndOfAlbum : SleepTimerOption
    data class AfterSongs(val count: Int) : SleepTimerOption
}

data class SleepTimerState(
    val endsAtMs: Long? = null,
    val endOfTrack: Boolean = false,
    val endOfAlbum: Boolean = false,
    val songsLeft: Int? = null,
) {
    val isActive: Boolean get() = endsAtMs != null || endOfTrack || endOfAlbum || songsLeft != null
}

/** Shared no-op A–B repeat state for controllers (test fakes) that do not implement it. */
private val NoAbRepeat = kotlinx.coroutines.flow.MutableStateFlow(AbRepeatState())

/**
 * Single entry point for playback. Routes commands to:
 *  1. the local Media3 player when local files are playing,
 *  2. the Spotify App Remote SDK when connected (primary for Spotify content),
 *  3. the Web API Spotify Connect endpoints otherwise (remote devices).
 */
interface PlaybackController {
    val state: StateFlow<PlaybackState>
    val connection: StateFlow<RemoteConnectionState>

    /** From App Remote capabilities: false for Spotify Free (shuffle-only on mobile). */
    val canPlayOnDemand: StateFlow<Boolean?>
    val events: SharedFlow<PlayerEvent>
    val sleepTimer: StateFlow<SleepTimerState>

    fun connectSpotify(context: Context)
    fun disconnectSpotify()

    fun play(request: PlayRequest)
    fun playLocal(tracks: List<LocalTrack>, startIndex: Int)

    /** Plays non-Spotify media (free tracks, previews, radio, local files) on the device. */
    fun playMedia(items: List<com.spotineil.core.model.PlayableMedia>, startIndex: Int, startPositionMs: Long = 0L)
    fun togglePlayPause()

    /** Pauses whatever is playing (e.g. before YouTube's own player starts a video). */
    fun pause() {
        if (state.value.isPlaying) togglePlayPause()
    }

    /** Stops whatever is playing (used when the panel bans this device/account). */
    fun stop() {
        pause()
    }

    fun next()
    fun previous()
    fun seekTo(positionMs: Long)

    /** Voice control: speed of the song now playing (1 = normal). Applies to on-device playback. */
    fun setVoiceSpeed(speed: Float) {}
    fun toggleShuffle()
    fun cycleRepeat()
    fun addToQueue(uri: String)

    /** Replaces everything after the current item (Start radio / autoplay) without interrupting it. */
    fun setUpNext(items: List<com.spotineil.core.model.PlayableMedia>)

    suspend fun queue(): PlaybackQueue
    /** Only effective for reorderable (local) queues; indices are within `upcoming`. */
    fun moveQueueItem(from: Int, to: Int)

    /** Plays [items] right after the current song (starts them if nothing is playing). */
    fun playNext(items: List<com.spotineil.core.model.PlayableMedia>)

    /** Adds [items] at the end of the queue (starts them if nothing is playing). */
    fun addToQueueEnd(items: List<com.spotineil.core.model.PlayableMedia>)

    /** Removes an upcoming song; [index] is within `upcoming`. */
    fun removeQueueItem(index: Int)

    /** Fires after the queue was changed by hand (reorder, remove, play next, add). */
    val queueEdits: SharedFlow<Unit>

    suspend fun devices(): List<Device>
    fun transferTo(device: Device)

    fun setSleepTimer(option: SleepTimerOption?)

    /** Karaoke "vocals off": where taking the singer's voice out of the song stands. */
    val voiceRemoval: StateFlow<VoiceRemoval>

    /** Whether the voice model (~39 MB) is on the phone; without it, turning vocals off downloads it first. */
    val voiceModelDownloaded: Boolean

    /** Karaoke mode is open (the player reads ahead so the voice can be found in time). Closing it brings vocals back. */
    fun setKaraokeOpen(open: Boolean)

    /** Takes the singer's voice out of songs played on this phone (downloading the model first if needed), or brings it back. */
    fun setVocalsRemoved(removed: Boolean)

    /** Output level of on-device playback, 0..1 (used to fade between personal and party music). */
    suspend fun setVolume(volume: Float)

    /** Loud-listening reminder is showing (Settings → Playback → Hearing warning). */
    val hearingWarning: StateFlow<Boolean> get() = NoHearingWarning
    fun dismissHearingWarning() {}

    /** A–B repeat points of the current song (karaoke practice). */
    val abRepeat: StateFlow<AbRepeatState> get() = NoAbRepeat

    /** Marks A, then B, then clears (see [nextAbRepeatOnTap]). */
    fun cycleAbRepeat() {}
    fun clearAbRepeat() {}

    /** Jumps back to a song that already played in this queue; [index] is within `history`. */
    suspend fun playHistoryItem(index: Int): Boolean = false
}

private val NoHearingWarning = kotlinx.coroutines.flow.MutableStateFlow(false)

/** Karaoke "vocals off" state. */
sealed interface VoiceRemoval {
    /** The song plays as it is. */
    data object Off : VoiceRemoval

    /** Getting the voice model, 0..1. */
    data class Downloading(val progress: Float) : VoiceRemoval

    /** Finding the voice in the next part of the song (a few seconds). */
    data object Preparing : VoiceRemoval

    /** The voice is being taken out. */
    data object Removing : VoiceRemoval

    /** The model couldn't be downloaded or run. */
    data object Failed : VoiceRemoval
}
