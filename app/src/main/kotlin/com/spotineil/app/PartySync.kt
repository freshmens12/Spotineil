package com.spotineil.app

import com.spotineil.core.common.ApplicationScope
import com.spotineil.core.common.BanGate
import com.spotineil.core.data.panel.PartyFollowDecision
import com.spotineil.core.data.panel.PartyProjection
import com.spotineil.core.data.panel.partyFollowDecision
import com.spotineil.core.data.panel.PartyRepository
import com.spotineil.core.data.panel.PartySeen
import com.spotineil.core.data.panel.shouldPushPartyState
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.spotineil.core.player.PlaybackController
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/**
 * Keeps this phone in step with its Listen Party room. While a room is joined (or hosted) it
 * follows the room socket when one is connected (every accepted change arrives at once) and
 * polls the panel every few seconds when it is not: as host it reports its queue and progress
 * and adopts songs guests added; as guest it follows the room — same song, play/pause, and
 * position (seeking when it drifts more than a couple of seconds). Guests also walk the
 * room's own timeline, so the music keeps going when the host leaves the app. The room ending
 * on the panel ends the local party; whatever was playing here keeps playing.
 *
 * Leaving the app's foreground (Home button, app closed) counts as leaving the party: the
 * process-lifecycle stop below leaves at once, and a killed app is covered by the panel's
 * own membership window plus the repository never restoring membership on a cold start.
 * While this phone plays its own song (not a room song), the player is left alone and
 * nothing is pushed into the room; opening the party screen adopts the room again.
 */
@Singleton
class PartySync @Inject constructor(
    private val party: PartyRepository,
    private val player: PlaybackController,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private var started = false

    /**
     * The room this phone has already adopted (switched its player onto) in the current
     * membership. The personal-playback guard only applies after adoption: the first round
     * after joining/rejoining always adopts, even if a personal song is playing.
     */
    private var adoptedCode: String? = null

    fun start() {
        if (started) return
        started = true
        // Backing out of the party is handled by the screen; leaving the app itself is
        // handled here: the app going to the background leaves the party.
        scope.launch(Dispatchers.Main) {
            ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) {
                    party.leave()
                }
            })
        }
        scope.launch {
            party.room.collectLatest { room ->
                if (room == null) {
                    adoptedCode = null
                    adoptPending = false
                    resetLastPush()
                    return@collectLatest
                }
                while (true) {
                    runTick()
                    // Over the socket the rounds ride the 1 s cadence (host pushes, drift
                    // checks); without it, the REST poll at its usual pace.
                    delay(if (party.socketConnected.value) SOCKET_TICK_MS else POLL_MS)
                }
            }
        }
        // Queue edits and transport taps ask for an immediate round instead of waiting
        // out the poll delay, so the new song shows up in the room straight away.
        scope.launch {
            party.syncRequests.collect { runTick() }
        }
        // Socket snapshots run a round at once, so a change reaches this phone within a
        // round-trip instead of at the next poll; the round decides from that snapshot.
        scope.launch {
            party.socketSnapshots.collect { seen -> runTick(seen) }
        }
        // Playback events (song change, play, pause) report at once instead of waiting for
        // the next round; the push throttle in hostTick/guestTick keeps the cadence sane.
        scope.launch {
            player.state
                .map { it.track?.media?.mediaId to it.isPlaying }
                .distinctUntilChanged()
                .collect { if (party.room.value != null) runTick() }
        }
        // Party audio switched back on (join, rejoin, party screen opened): adopt the
        // room on the next round even if this phone is playing its own song right now.
        scope.launch {
            party.partyAudioOn.collect {
                adoptPending = true
                runTick()
            }
        }
    }

    @Volatile
    private var adoptPending = false

    private val tickMutex = Mutex()

    @Volatile
    private var tickPending = false

    /**
     * Runs one sync round at a time; requests arriving mid-round queue exactly one more.
     * A snapshot that arrives mid-round is not lost: the queued round re-reads the live
     * state the repository already folded that snapshot into.
     */
    private suspend fun runTick(seenOverride: PartySeen? = null) {
        if (!tickMutex.tryLock()) {
            tickPending = true
            return
        }
        try {
            do {
                val first = tickPending
                tickPending = false
                runCatching { tick(if (first) null else seenOverride) }
            } while (tickPending)
        } finally {
            tickMutex.unlock()
        }
    }

    private suspend fun tick(seenOverride: PartySeen? = null) {
        if (party.room.value == null) return
        // A socket snapshot that just landed is the round — nothing to fetch. Between
        // broadcasts the loop ticks on the last snapshot (host pushes ride that cadence);
        // only with the socket down does a round poll REST, as before.
        val seen = seenOverride ?: run {
            val latest = if (party.socketConnected.value) party.live.value else party.poll()
            latest ?: return
        }
        // A banned phone plays nothing; polls keep running so an unban is noticed.
        if (BanGate.banned.value) return
        if (seen.youAreHost) hostTick(seen) else guestTick(seen)
    }

    // The last state this phone successfully reported, per room. The socket broadcasts every
    // accepted push back to this phone too, so re-pushing an unchanged state would loop;
    // shouldPushPartyState decides (immediate on song/play change, then 1 s while playing).
    private var lastPushCode: String? = null
    private var lastPushIndex = -1
    private var lastPushIsPlaying = false
    private var lastPushAtMs = -1L
    private var lastPushPositionMs = -1L

    private fun resetLastPush() {
        lastPushCode = null
        lastPushIndex = -1
        lastPushIsPlaying = false
        lastPushAtMs = -1L
        lastPushPositionMs = -1L
    }

    private suspend fun pushStateThrottled(code: String, index: Int, isPlaying: Boolean, positionMs: Long) {
        if (lastPushCode != code) resetLastPush()
        val now = System.currentTimeMillis()
        if (
            !shouldPushPartyState(
                lastPushIndex, lastPushIsPlaying, lastPushAtMs, now, index, isPlaying,
                positionMs, lastPushPositionMs,
            )
        ) {
            return
        }
        // Only a landed push counts: a failed one is retried on the next round instead of
        // being remembered as sent.
        if (party.pushState(index, isPlaying, positionMs)) {
            lastPushCode = code
            lastPushIndex = index
            lastPushIsPlaying = isPlaying
            lastPushAtMs = now
            lastPushPositionMs = positionMs
        }
    }

    private suspend fun hostTick(seen: PartySeen) {
        val now = System.currentTimeMillis()
        val state = player.state.value
        val projection = seen.projection(now)
        val wanted = seen.tracks.getOrNull(projection.index)
        // This phone is playing its own song, not the party's: leave the player alone and
        // never push the personal queue into the room. The poll above still counts this
        // phone as present; opening the party screen turns party audio back on. Only once
        // this membership has adopted the room — right after (re)joining, the adopt block
        // below runs instead, so a personal song never survives a join.
        val playingNow = state.track?.media
        if (
            !adoptPending && adoptedCode == seen.code && playingNow != null &&
            seen.tracks.none { it.mediaId == playingNow.mediaId }
        ) {
            party.setPartyAudioActive(false)
            return
        }
        // Coming back to a room (rejoined, or the party screen opened again): follow the
        // room's timeline first, so the guests are not yanked back to where this phone stopped.
        if (party.partyAudioActive.value && (adoptedCode != seen.code || adoptPending)) {
            adoptPending = false
            adoptedCode = seen.code
            val current = state.track?.media
            val away = wanted != null && (
                current == null ||
                    current.mediaId != wanted.mediaId ||
                    abs(state.estimatedPosition(now) - projection.positionMs) > ADOPT_DRIFT_MS ||
                    (seen.isPlaying && !state.isPlaying)
                )
            if (away) {
                adopt(seen, projection)
                return
            }
        }

        val queue = runCatching { player.queue() }.getOrNull() ?: return
        val currentMedia = queue.current?.media ?: state.track?.media
        if (currentMedia == null) {
            // The host has nothing playing: take the room's current song (only while party
            // audio is on), then report next tick. With personal audio detached, an empty
            // player stays empty instead of the party seizing it.
            if (party.partyAudioActive.value) adopt(seen, projection)
            return
        }
        val currentId = currentMedia.mediaId
        val localMedia = (listOfNotNull(queue.current) + queue.upcoming).mapNotNull { it.media }
        // Songs a guest added (or the host approved) are not in this phone's queue yet: add them.
        // Only songs at or after the room's current one can be missing; anything before it has
        // already played and must not be queued again.
        val known = localMedia.mapTo(HashSet()) { it.mediaId }
        val extras = seen.tracks.drop(projection.index).filter { it.mediaId !in known }
        if (extras.isNotEmpty()) {
            runCatching { player.addToQueueEnd(extras) }
        }
        val refreshed = runCatching { player.queue() }.getOrNull() ?: queue
        val refreshedMedia = (listOfNotNull(refreshed.current) + refreshed.upcoming).mapNotNull { it.media }
        if (refreshedMedia.none { it.mediaId == currentId }) return
        // Keep the songs already played in the room's list too. That keeps every index stable, so
        // a guest never lands on the wrong song while the host's queue drops what has played.
        val roomCurrent = seen.tracks.indexOfFirst { it.mediaId == currentId }
        val prefix = if (roomCurrent >= 0) {
            seen.tracks.take(roomCurrent)
        } else {
            seen.tracks.take(projection.index)
        }
        var merged = prefix + refreshedMedia
        if (merged.size > MAX_SNAPSHOT) merged = merged.takeLast(MAX_SNAPSHOT)
        val mergedIndex = merged.indexOfFirst { it.mediaId == currentId }.coerceAtLeast(0)
        val replaced = if (merged.map { it.mediaId } != seen.tracks.map { it.mediaId }) {
            party.replaceTracks(merged)
        } else {
            true
        }
        // Only move the room's pointer when the list it points into is the one the panel has.
        val pushIndex = if (replaced) mergedIndex else seen.tracks.indexOfFirst { it.mediaId == currentId }
        if (pushIndex < 0) return
        val stateNow = player.state.value
        pushStateThrottled(
            seen.code,
            pushIndex,
            stateNow.isPlaying,
            stateNow.estimatedPosition(System.currentTimeMillis()),
        )
    }

    private suspend fun guestTick(seen: PartySeen) {
        if (seen.tracks.isEmpty()) return
        val now = System.currentTimeMillis()
        val projection = seen.projection(now)
        val wanted = seen.tracks.getOrNull(projection.index) ?: return
        val state = player.state.value
        val currentId = state.track?.media?.mediaId
        // The guest is playing their own song: do not drag the player back to the party.
        // The room keeps its own timeline for everyone else; opening the party screen (or
        // rejoining) turns party audio back on and this phone adopts the room again. As
        // with the host, the guard only applies once this membership has adopted the room:
        // the first round after (re)joining switches to the party song (fading the personal
        // one out first) instead of detaching again.
        if (
            !adoptPending && adoptedCode == seen.code && currentId != null &&
            seen.tracks.none { it.mediaId == currentId }
        ) {
            party.setPartyAudioActive(false)
            return
        }
        if (currentId == null && !party.partyAudioActive.value && !adoptPending) return
        // Open control (the host turned approval off, so the panel says can_control): this
        // phone drives the room like the host. Report the local song, play state and position
        // each round and keep the upcoming list in step, instead of following the room — the
        // panel stops the host's own reports from overwriting a guest's control (see the
        // party panel prompt). Until the panel sends can_control this never runs.
        val controlIndex = currentId?.let { id -> seen.tracks.indexOfFirst { it.mediaId == id } } ?: -1
        if (seen.canControl && controlIndex >= 0) {
            adoptPending = false
            adoptedCode = seen.code
            pushStateThrottled(seen.code, controlIndex, state.isPlaying, state.estimatedPosition(now))
            val queue = runCatching { player.queue() }.getOrNull()
            val upcoming = queue?.upcoming.orEmpty().mapNotNull { it.media }
            val wantedUpcoming = seen.tracks.drop(controlIndex + 1)
            if (upcoming.map { it.mediaId } != wantedUpcoming.map { it.mediaId }) {
                player.setUpNext(wantedUpcoming)
            }
            return
        }
        // The local player already advanced past the projection (the host is away and the
        // metadata durations drift from the real streams, or a song of unknown length
        // stopped the walk): keep going from the local song instead of yanking back.
        val localIndex = currentId?.let { id -> seen.tracks.indexOfFirst { it.mediaId == id } } ?: -1
        if (partyFollowDecision(localIndex, projection.index) == PartyFollowDecision.AcceptLocalAhead) {
            adoptPending = false
            adoptedCode = seen.code
            val queue = runCatching { player.queue() }.getOrNull()
            val upcoming = queue?.upcoming.orEmpty().mapNotNull { it.media }
            val wantedUpcoming = seen.tracks.drop(localIndex + 1)
            if (upcoming.map { it.mediaId } != wantedUpcoming.map { it.mediaId }) {
                player.setUpNext(wantedUpcoming)
            }
            when {
                !seen.isPlaying && state.isPlaying -> player.pause()
                seen.isPlaying && !state.isPlaying -> player.togglePlayPause()
            }
            return
        }
        if (currentId != wanted.mediaId) {
            switchToPartySong(currentId != null && state.isPlaying) {
                player.playMedia(seen.tracks, projection.index, projection.positionMs)
            }
            if (!seen.isPlaying) player.pause()
            adoptPending = false
            adoptedCode = seen.code
            return
        }
        adoptPending = false
        adoptedCode = seen.code

        // Keep the upcoming list identical to the room's (approved songs, removed songs).
        val queue = runCatching { player.queue() }.getOrNull()
        val upcoming = queue?.upcoming.orEmpty().mapNotNull { it.media }
        val wantedUpcoming = seen.tracks.drop(projection.index + 1)
        if (upcoming.map { it.mediaId } != wantedUpcoming.map { it.mediaId }) {
            player.setUpNext(wantedUpcoming)
        }

        when {
            seen.isPlaying && !state.isPlaying -> player.togglePlayPause()
            !seen.isPlaying && state.isPlaying -> player.pause()
            seen.isPlaying -> {
                val mine = state.estimatedPosition(now)
                if (abs(mine - projection.positionMs) > DRIFT_MS) player.seekTo(projection.positionMs)
            }
            !seen.isPlaying -> {
                if (abs(state.estimatedPosition(now) - projection.positionMs) > DRIFT_MS) {
                    player.seekTo(projection.positionMs)
                }
            }
        }
    }

    /** Starts (or moves to) the room's current song at its projected position. */
    private suspend fun adopt(seen: PartySeen, projection: PartyProjection) {
        if (seen.tracks.isEmpty()) return
        val wanted = seen.tracks.getOrNull(projection.index) ?: return
        val stateNow = player.state.value
        val current = stateNow.track?.media
        if (current?.mediaId != wanted.mediaId) {
            // Coming from a personal song: fade it out and close it, then bring the party
            // song in. With nothing audible playing there is nothing to fade.
            switchToPartySong(current != null && stateNow.isPlaying) {
                player.playMedia(seen.tracks, projection.index, projection.positionMs)
            }
        } else {
            player.seekTo(projection.positionMs)
        }
        if (!seen.isPlaying) {
            player.pause()
        } else if (!player.state.value.isPlaying) {
            player.togglePlayPause()
        }
    }

    /**
     * Switches this phone from whatever it is playing to the party song. When a personal
     * song is audibly playing, it fades out and stops first, and the party song fades in
     * at its position; volume always returns to full afterwards.
     */
    private suspend fun switchToPartySong(fade: Boolean, play: () -> Unit) {
        if (!fade) {
            play()
            return
        }
        try {
            for (step in 1..FADE_STEPS) {
                runCatching { player.setVolume(1f - step.toFloat() / FADE_STEPS) }
                delay(FADE_STEP_MS)
            }
            play()
        } finally {
            // NonCancellable: leaving the party mid-fade must still bring the volume back up.
            withContext(NonCancellable) {
                for (step in 1..FADE_STEPS) {
                    runCatching { player.setVolume(step.toFloat() / FADE_STEPS) }
                    delay(FADE_STEP_MS)
                }
                runCatching { player.setVolume(1f) }
            }
        }
    }

    private companion object {
        const val POLL_MS = 2_000L
        const val SOCKET_TICK_MS = 1_000L
        const val DRIFT_MS = 2_500L
        const val ADOPT_DRIFT_MS = 5_000L
        const val MAX_SNAPSHOT = 500
        /** Fade out + in when joining switches this phone from a personal song to the party's. */
        const val FADE_STEPS = 10
        const val FADE_STEP_MS = 45L
    }
}
