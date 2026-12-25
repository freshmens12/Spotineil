package com.spotineil.core.player

import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.spotify.android.appremote.api.error.CouldNotFindSpotifyApp
import com.spotify.android.appremote.api.error.NotLoggedInException
import com.spotineil.core.common.ApplicationScope
import com.spotineil.core.data.repository.ConnectRepository
import com.spotineil.core.data.repository.ListeningTimeRepository
import com.spotineil.core.data.repository.QueuePersistenceRepository
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.data.repository.SkipSegmentsRepository
import com.spotineil.core.model.TransitionMode
import com.spotineil.core.model.UserSettings
import com.spotineil.core.model.Device
import com.spotineil.core.model.LocalTrack
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.toPlayable
import com.spotineil.core.model.PlaybackQueue
import com.spotineil.core.model.PlaybackState
import com.spotineil.core.model.PlaybackSource
import com.spotineil.core.model.RemoteConnectionState
import com.spotineil.core.model.SpotineilException
import com.spotineil.core.network.auth.Clock
import com.spotineil.core.player.connect.ConnectEngine
import com.spotineil.core.player.local.LocalEngine
import com.spotineil.core.player.remote.SpotifyRemoteEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Singleton
class DefaultPlaybackController @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val remote: SpotifyRemoteEngine,
    private val connect: ConnectEngine,
    private val local: LocalEngine,
    private val connectRepository: ConnectRepository,
    private val queuePersistence: QueuePersistenceRepository,
    @ApplicationScope private val scope: CoroutineScope,
    private val clock: Clock,
    private val settingsRepo: SettingsRepository,
    private val skipSegmentsRepo: SkipSegmentsRepository,
    private val listeningTime: ListeningTimeRepository,
) : PlaybackController {

    /** Latest settings, for the custom fade transitions (see the fade helpers below). */
    private val settingsState = settingsRepo.settings
        .stateIn(scope, SharingStarted.Eagerly, UserSettings())

    /** Every per-song intro/outro skip setting, for the watcher below. */
    private val skipSegmentsState = skipSegmentsRepo.segments
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** True after the user starts local playback; false once Spotify content is requested. */
    private val localActive = MutableStateFlow(false)

    /** Completed when the cold-start queue restore below has run (matched or not). */
    private val restored = kotlinx.coroutines.CompletableDeferred<Unit>()

    private var inForeground = false

    /** When the listener last seeked by hand, so the outro watcher never treats a seek as playing into the outro. */
    @Volatile private var lastSeekAtEpochMs = 0L

    override val state: StateFlow<PlaybackState> = combine(
        remote.state, connect.state, local.state, localActive,
    ) { r, c, l, isLocal ->
        val s = when {
            isLocal && l != null -> l
            r != null && r.track != null -> r
            c != null && c.track != null -> c
            l != null -> l
            else -> PlaybackState()
        }
        s
    }.stateIn(scope, SharingStarted.Eagerly, PlaybackState())

    override val connection: StateFlow<RemoteConnectionState> = remote.connection
    override val canPlayOnDemand: StateFlow<Boolean?> = remote.canPlayOnDemand

    private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 8)
    override val events: SharedFlow<PlayerEvent> = _events.asSharedFlow()

    private val _sleepTimer = MutableStateFlow(SleepTimerState())
    override val sleepTimer: StateFlow<SleepTimerState> = _sleepTimer.asStateFlow()

    private val _hearingWarning = MutableStateFlow(false)
    override val hearingWarning: StateFlow<Boolean> = _hearingWarning.asStateFlow()

    private val _abRepeat = MutableStateFlow(AbRepeatState())
    override val abRepeat: StateFlow<AbRepeatState> = _abRepeat.asStateFlow()

    private val voiceModels = com.spotineil.core.player.local.VoiceModelStore(appContext)
    private var voiceModelDownload: kotlinx.coroutines.Job? = null

    init {
        com.spotineil.core.player.local.KaraokeAudio.loadModel = { voiceModels.load() }
    }

    init {
        // Count actual music playback only (not paused, buffering or loading), across sessions and
        // while the app is in the background. The app scope keeps this running while the process
        // lives; the foreground playback service keeps the process alive while music plays.
        scope.launch {
            var lastTick = SystemClock.elapsedRealtime()
            var pendingMs = 0L
            while (isActive) {
                delay(1_000L)
                val now = SystemClock.elapsedRealtime()
                val delta = (now - lastTick).coerceAtLeast(0L)
                lastTick = now
                val s = state.value
                val active = s.track != null && s.isPlaying && !s.isBuffering && !s.isLoading
                if (active) {
                    pendingMs += delta
                    if (pendingMs >= 5_000L) {
                        listeningTime.addListeningMs(pendingMs)
                        pendingMs = 0L
                    }
                } else if (pendingMs > 0L) {
                    listeningTime.addListeningMs(pendingMs)
                    pendingMs = 0L
                }
            }
        }
    }

    override fun dismissHearingWarning() {
        _hearingWarning.value = false
    }

    override fun cycleAbRepeat() {
        _abRepeat.value = nextAbRepeatOnTap(_abRepeat.value, state.value.estimatedPosition(clock.now()))
    }

    override fun clearAbRepeat() {
        _abRepeat.value = AbRepeatState()
    }

    override suspend fun playHistoryItem(index: Int): Boolean =
        if (route() == Route.Local) runCatching { local.playHistoryItem(index) }.getOrDefault(false) else false

    override val voiceRemoval: StateFlow<VoiceRemoval> = com.spotineil.core.player.local.KaraokeAudio.state

    override val voiceModelDownloaded: Boolean get() = voiceModels.installed()

    override fun setKaraokeOpen(open: Boolean) {
        if (!open) voiceModelDownload?.cancel()
        com.spotineil.core.player.local.KaraokeAudio.setArmed(open)
    }

    override fun setVocalsRemoved(removed: Boolean) {
        val karaoke = com.spotineil.core.player.local.KaraokeAudio
        voiceModelDownload?.cancel()
        if (!removed || voiceModels.installed()) {
            karaoke.setRemoveVoice(removed)
            return
        }
        voiceModelDownload = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            karaoke.setState(VoiceRemoval.Downloading(0f))
            val ok = runCatching {
                kotlinx.coroutines.runInterruptible {
                    voiceModels.download { p -> karaoke.setState(VoiceRemoval.Downloading(p)) }
                }
            }.isSuccess
            if (!isActive) return@launch
            if (ok && karaoke.armed) karaoke.setRemoveVoice(true)
            else karaoke.setState(if (ok) VoiceRemoval.Off else VoiceRemoval.Failed)
        }
    }
    private var sleepJob: Job? = null

    init {
        scope.launch(Dispatchers.Main) {
            ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    inForeground = true
                    updatePolling()
                }

                override fun onStop(owner: LifecycleOwner) {
                    inForeground = false
                    connect.stopPolling()
                }
            })
        }
        scope.launch { remote.connection.collect { updatePolling() } }

        // Put the last queue back on a cold start, ready at the spot it left off — but paused.
        // Opening the app must never start music on its own.
        scope.launch {
            try {
                val saved = queuePersistence.load() ?: return@launch
                if (saved.source != PlaybackSource.Local) return@launch
                val current = saved.queue.current?.media ?: return@launch
                // The saved queue is the song that was playing followed by what came after it.
                val items = listOf(current) + saved.queue.upcoming.mapNotNull { it.media }
                local.restore(items, startIndex = 0, startPositionMs = saved.positionMs)
                // Hand the controls to the on-device player as well. Without this the song showed in
                // the player but route() stayed None, so play, next and previous did nothing at all.
                localActive.value = true
            } finally {
                if (!restored.isCompleted) restored.complete(Unit)
            }
        }

        // Loud-listening warning (Settings → Playback → Hearing warning): checks the phone's
        // media volume every 5 s while on-device music plays and warns after an hour of loud play.
        scope.launch {
            var guard = HearingGuardState()
            while (isActive) {
                delay(5_000L)
                val settings = settingsState.value
                if (!settings.hearingWarningEnabled || route() != Route.Local) {
                    guard = HearingGuardState()
                    continue
                }
                val audio = appContext.getSystemService(AudioManager::class.java)
                val max = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
                val mediaFraction = if (audio != null && max > 0) {
                    audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
                } else 0f
                val playing = state.value.isPlaying
                val level = if (playing) mediaFraction * HearingProtection.capFraction else 0f
                val next = advanceHearingGuard(guard, SystemClock.elapsedRealtime(), playing, level)
                guard = next
                if (next.shouldWarn) _hearingWarning.value = true
            }
        }

        // A–B repeat (karaoke practice): jumps back to A once playback reaches B. Clearing on a
        // new song or when leaving on-device playback happens in the same loop.
        scope.launch {
            var lastUri: String? = null
            var lastLoopAt = 0L
            while (isActive) {
                val s = state.value
                val uri = s.track?.uri
                if (uri != lastUri) {
                    lastUri = uri
                    if (_abRepeat.value != AbRepeatState()) _abRepeat.value = AbRepeatState()
                }
                val ab = _abRepeat.value
                if (route() != Route.Local) {
                    if (ab != AbRepeatState()) _abRepeat.value = AbRepeatState()
                } else if (ab.isLooping && s.isPlaying && !com.spotineil.core.player.local.PartyGate.locked.value) {
                    val pos = s.estimatedPosition(clock.now())
                    val now = System.currentTimeMillis()
                    if (shouldLoopBack(ab, pos) && now - lastLoopAt >= AB_LOOP_GUARD_MS) {
                        lastLoopAt = now
                        lastSeekAtEpochMs = now
                        runCatching { local.seekTo(ab.aMs!!) }
                    }
                }
                delay(200L)
            }
        }

        // Save the queue whenever the song changes or playback pauses, position included.
        scope.launch {
            state.filter { it.source == PlaybackSource.Local && it.track != null }
                .distinctUntilChangedBy { it.track?.uri to it.isPlaying }
                .collect { s ->
                    if (route() == Route.Local) {
                        queuePersistence.save(PlaybackSource.Local, queue(), s.positionMs)
                    }
                }
        }
        // ...and periodically while playing, so being killed mid-song (swiping the app away)
        // still restores the spot instead of the start of the song.
        scope.launch {
            while (isActive) {
                delay(5_000L)
                val s = state.value
                if (route() == Route.Local && s.track != null && s.isPlaying) {
                    queuePersistence.save(
                        PlaybackSource.Local,
                        queue(),
                        s.estimatedPosition(System.currentTimeMillis()),
                    )
                }
            }
        }
    }

    /** Poll the Web API only when App Remote can't give us push updates. */
    private fun updatePolling() {
        if (inForeground && !remote.isConnected) connect.startPolling() else connect.stopPolling()
    }

    private enum class Route { Local, Remote, Connect, None }

    private fun route(): Route = when {
        // Once the user started a song in Spotineil, its own player handles every control, even
        // for the moment while the next song is still loading and has no media yet.
        localActive.value -> Route.Local
        remote.isConnected -> Route.Remote
        // No Spotify account (the free app): there is nothing to remote-control.
        !connect.isAvailable -> Route.None
        else -> Route.Connect
    }

    /** Commands run on the main thread: required by MediaController, and safe for App Remote. */
    private fun command(block: suspend () -> Unit) {
        scope.launch(Dispatchers.Main.immediate) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _events.tryEmit(e.toPlayerEvent())
            }
        }
    }

    private fun Throwable.toPlayerEvent(): PlayerEvent = when (this) {
        is SpotineilException.Forbidden -> PlayerEvent.PremiumRequired
        is SpotineilException.NotFound -> PlayerEvent.NoActiveDevice
        is CouldNotFindSpotifyApp -> PlayerEvent.SpotifyNotInstalled
        is NotLoggedInException -> PlayerEvent.SpotifyNotLoggedIn
        else -> PlayerEvent.Error(message)
    }

    override fun connectSpotify(context: Context) = remote.connect(context, showAuthView = true)

    override fun disconnectSpotify() {
        remote.disconnect()
        connect.stopPolling()
    }

    /**
     * Reconnects App Remote (without UI) when the process was cold, e.g. a widget tap, so
     * Spotify content keeps going through the Spotify app rather than the Premium-only Web API.
     */
    private suspend fun ensureRemote() {
        if (!remote.isConnected && remote.isSpotifyInstalled(appContext)) remote.connectAndAwait(appContext)
    }

    private suspend fun routeEnsuringRemote(): Route {
        // A widget tap can be the first thing a cold process does: give the saved-queue
        // restore a brief chance to land, so the tap controls the restored song instead
        // of racing the restore and finding no route at all.
        if (!localActive.value && !local.hasMedia) {
            runCatching { kotlinx.coroutines.withTimeoutOrNull(3_000) { restored.await() } }
        }
        if (!(localActive.value && local.hasMedia)) ensureRemote()
        return route()
    }

    override fun play(request: PlayRequest) = command {
        localActive.value = false
        local.pause()
        ensureRemote()
        if (remote.isConnected) {
            remote.play(request)
        } else {
            request.shuffle?.let { connectRepository.setShuffle(it) }
            when {
                request.contextUri != null -> connectRepository.play(contextUri = request.contextUri, offsetIndex = request.index)
                request.uri != null -> connectRepository.play(uris = listOf(request.uri))
            }
            connect.refreshSoon()
        }
    }

    override fun playLocal(tracks: List<LocalTrack>, startIndex: Int) =
        playMedia(tracks.map { it.toPlayable() }, startIndex)

    override fun playMedia(items: List<PlayableMedia>, startIndex: Int, startPositionMs: Long) = command {
        if (items.isEmpty()) return@command
        if (remote.isConnected && remote.state.value?.isPlaying == true) runCatching { remote.pause() }
        localActive.value = true
        local.play(items, startIndex, startPositionMs)
        startFadeIn()
    }

    override fun stop() = command {
        when (route()) {
            Route.Local -> local.stop()
            Route.Remote -> remote.pause()
            Route.Connect -> {
                connectRepository.pause()
                connect.refreshSoon()
            }
            Route.None -> Unit
        }
    }

    override fun togglePlayPause() = command {
        val playing = state.value.isPlaying
        when (routeEnsuringRemote()) {
            Route.Local -> {
                val audio = settingsState.value.audio
                if (playing && audio.fadeOutEnabled) {
                    // Fade out first, then pause (the sleep timer's pattern, on this phone only).
                    startFadeOutThen(audio.fadeOutSeconds * 1000L) { local.pause() }
                } else {
                    local.togglePlayPause()
                    if (!playing && audio.fadeInEnabled && audio.fadeOnResume) startFadeIn()
                }
            }
            Route.Remote -> if (playing) remote.pause() else remote.resume()
            Route.None -> Unit
            Route.Connect -> {
                if (playing) connectRepository.pause() else connectRepository.resume()
                connect.refreshSoon()
            }
        }
    }

    override fun next() = command {
        when (routeEnsuringRemote()) {
            Route.Local -> skipWithFade(next = true)
            Route.Remote -> remote.next()
            Route.None -> Unit
            Route.Connect -> { connectRepository.next(); connect.refreshSoon() }
        }
    }

    override fun previous() = command {
        when (routeEnsuringRemote()) {
            Route.Local -> skipWithFade(next = false)
            Route.Remote -> remote.previous()
            Route.None -> Unit
            Route.Connect -> { connectRepository.previous(); connect.refreshSoon() }
        }
    }

    override fun setVoiceSpeed(speed: Float) = command { local.setVoiceSpeed(speed) }

    override fun seekTo(positionMs: Long) = command {
        lastSeekAtEpochMs = System.currentTimeMillis()
        // Never seek onto (or past) the very end: the player would end the song and move on,
        // which feels like the seek skipped the song. The displayed length can also be a little
        // longer than the stream's, so keep a small foot of room at the end.
        val duration = state.value.track?.durationMs ?: 0L
        val target = if (duration > SEEK_FOOT_MS * 2) positionMs.coerceIn(0L, duration - SEEK_FOOT_MS) else positionMs.coerceAtLeast(0L)
        when (route()) {
            Route.Local -> local.seekTo(target)
            Route.Remote -> remote.seekTo(target)
            Route.None -> Unit
            Route.Connect -> { connectRepository.seek(target); connect.refreshSoon() }
        }
    }

    override fun toggleShuffle() = command {
        val enabled = !state.value.shuffle
        when (route()) {
            Route.Local -> local.toggleShuffle()
            Route.Remote -> remote.setShuffle(enabled)
            Route.None -> Unit
            Route.Connect -> { connectRepository.setShuffle(enabled); connect.refreshSoon() }
        }
    }

    override fun cycleRepeat() = command {
        val mode = state.value.repeat.next()
        when (route()) {
            Route.Local -> local.cycleRepeat()
            Route.Remote -> remote.setRepeat(mode)
            Route.None -> Unit
            Route.Connect -> { connectRepository.setRepeat(mode); connect.refreshSoon() }
        }
    }

    override fun addToQueue(uri: String) = command {
        when (route()) {
            Route.Local -> if (uri.startsWith("ytmusic:")) local.addToQueue(uri)
                else _events.tryEmit(PlayerEvent.Error("Spotify tracks can't be queued during local playback"))
            Route.Remote -> remote.queue(uri)
            Route.None -> Unit
            Route.Connect -> connectRepository.addToQueue(uri)
        }
    }

    override fun setUpNext(items: List<PlayableMedia>) = command {
        if (route() == Route.Local) local.setUpNext(items)
    }

    override suspend fun queue(): PlaybackQueue =
        if (route() == Route.Local) local.queue() else connectRepository.queue()

    override fun moveQueueItem(from: Int, to: Int) {
        if (route() == Route.Local) command { local.moveUpcoming(from, to); _queueEdits.tryEmit(Unit) }
    }

    private val _queueEdits = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val queueEdits: SharedFlow<Unit> = _queueEdits.asSharedFlow()

    override fun playNext(items: List<PlayableMedia>) {
        if (items.isEmpty()) return
        if (!localActive.value || !local.hasMedia) return playMedia(items, 0)
        command { local.insertNext(items); _queueEdits.tryEmit(Unit) }
    }

    override fun addToQueueEnd(items: List<PlayableMedia>) {
        if (items.isEmpty()) return
        if (!localActive.value || !local.hasMedia) return playMedia(items, 0)
        command { local.append(items); _queueEdits.tryEmit(Unit) }
    }

    override fun removeQueueItem(index: Int) {
        if (route() == Route.Local) command { local.removeUpcoming(index); _queueEdits.tryEmit(Unit) }
    }

    override suspend fun devices(): List<Device> = connectRepository.devices()

    override fun transferTo(device: Device) = command {
        val id = device.id ?: return@command
        localActive.value = false
        local.pause()
        connectRepository.transfer(id, play = true)
        connect.refreshSoon()
    }

    override fun setSleepTimer(option: SleepTimerOption?) {
        sleepJob?.cancel()
        _sleepTimer.value = SleepTimerState()
        if (option == null) return
        sleepJob = scope.launch {
            try {
                when (option) {
                    is SleepTimerOption.Minutes -> {
                        val endsAt = clock.now() + option.minutes * 60_000L
                        _sleepTimer.value = SleepTimerState(endsAtMs = endsAt)
                        delay((endsAt - clock.now() - SLEEP_FADE_MS).coerceAtLeast(0))
                        fadeOut((endsAt - clock.now()).coerceIn(0, SLEEP_FADE_MS))
                    }
                    SleepTimerOption.EndOfTrack -> {
                        _sleepTimer.value = SleepTimerState(endOfTrack = true)
                        val startUri = state.value.track?.uri
                        while (isActive) {
                            val s = state.value
                            val duration = s.track?.durationMs ?: 0
                            val remaining = duration - s.estimatedPosition(clock.now())
                            if (s.track?.uri != startUri) break
                            if (duration > 0 && remaining <= END_OF_TRACK_FADE_MS) {
                                fadeOut(remaining.coerceAtLeast(0))
                                break
                            }
                            delay(500)
                        }
                    }
                    SleepTimerOption.EndOfAlbum -> {
                        _sleepTimer.value = SleepTimerState(endOfAlbum = true)
                        val startKey = albumKey(state.value.track)
                        val startUri = state.value.track?.uri
                        while (isActive) {
                            val s = state.value
                            val duration = s.track?.durationMs ?: 0
                            val remaining = duration - s.estimatedPosition(clock.now())
                            val queue = runCatching { local.queue() }.getOrNull()
                            if (queue == null) {
                                // No readable queue: behave like End of track for the starting song.
                                if (s.track?.uri != startUri) break
                                if (duration > 0 && remaining <= END_OF_TRACK_FADE_MS) {
                                    fadeOut(remaining.coerceAtLeast(0))
                                    break
                                }
                            } else {
                                if (albumKey(s.track) != startKey) {
                                    // The song changed to one outside the album (queue edited): stop quickly.
                                    fadeOut(END_OF_ALBUM_SHORT_FADE_MS)
                                    break
                                }
                                val nextAlbum = queue.upcoming.firstOrNull()?.media?.album
                                if (isLastOfAlbum(startKey, nextAlbum) && duration > 0 && remaining <= END_OF_TRACK_FADE_MS) {
                                    fadeOut(remaining.coerceAtLeast(0))
                                    break
                                }
                            }
                            delay(500)
                        }
                    }
                    is SleepTimerOption.AfterSongs -> {
                        var left = option.count.coerceIn(1, 50)
                        _sleepTimer.value = SleepTimerState(songsLeft = left)
                        var startUri = state.value.track?.uri
                        while (isActive) {
                            val s = state.value
                            val uri = s.track?.uri
                            if (uri != null && startUri != null && uri != startUri) {
                                left = (left - 1).coerceAtLeast(0)
                                startUri = uri
                                _sleepTimer.value = SleepTimerState(songsLeft = left)
                            }
                            val duration = s.track?.durationMs ?: 0
                            val remaining = duration - s.estimatedPosition(clock.now())
                            if (isLastCountedSong(left) && duration > 0 && remaining <= END_OF_TRACK_FADE_MS) {
                                fadeOut(remaining.coerceAtLeast(0))
                                break
                            }
                            delay(500)
                        }
                    }
                }
                if (state.value.isPlaying) pauseNow()
            } finally {
                // Back to full volume for next time (also when the timer is turned off mid-fade).
                if (route() == Route.Local) withContext(NonCancellable) { runCatching { local.setVolume(1f) } }
                _sleepTimer.value = SleepTimerState()
            }
        }
    }

    override suspend fun setVolume(volume: Float) {
        if (route() == Route.Local) runCatching { local.setVolume(volume) }
    }

    /** Lowers the volume to silence over [durationMs] (on-device playback only). */
    private suspend fun fadeOut(durationMs: Long) {
        if (route() != Route.Local || durationMs <= 0) return
        val steps = 30
        for (i in 1..steps) {
            runCatching { local.setVolume(1f - i.toFloat() / steps) }
            delay(durationMs / steps)
        }
    }

    // ---- Custom playback fades (Settings → Playback → Playback Fade) ----
    // One fade job at a time, like the sleep timer's: a new fade cancels the running one and
    // the volume always comes back to full. Fades never run while the sleep timer is active
    // (its own fade owns the volume then), nor while party mode is locked (a refused pause
    // must not first fade the music away), and automatic track changes keep Crossfade/AutoMix
    // to themselves. Disabled (the default), nothing here runs at all.

    private var fadeJob: kotlinx.coroutines.Job? = null
    private var fadeGeneration = 0

    private fun fadeAllowed(): Boolean =
        route() == Route.Local &&
            !_sleepTimer.value.isActive &&
            !com.spotineil.core.player.local.PartyGate.locked.value

    /** Fades the volume in from silence over the fade-in duration. No-op unless enabled here. */
    private fun startFadeIn() {
        val audio = settingsState.value.audio
        if (!audio.fadeInEnabled || !fadeAllowed()) return
        fadeJob?.cancel()
        val generation = ++fadeGeneration
        fadeJob = scope.launch {
            try {
                runCatching { local.setVolume(0f) }
                rampVolume(0f, 1f, audio.fadeInSeconds * 1000L)
            } finally {
                if (generation == fadeGeneration) restoreFullVolume()
            }
        }
    }

    /** Fades out over [durationMs], runs [after] (pause/skip), then restores the volume. */
    private fun startFadeOutThen(durationMs: Long, after: suspend () -> Unit) {
        if (!fadeAllowed()) {
            scope.launch { after() }
            return
        }
        fadeJob?.cancel()
        val generation = ++fadeGeneration
        fadeJob = scope.launch {
            try {
                rampVolume(1f, 0f, durationMs)
                after()
            } finally {
                if (generation == fadeGeneration) restoreFullVolume()
            }
        }
    }

    /** Next/previous on this phone, with the skip fades when the listener turned them on. */
    private suspend fun skipWithFade(next: Boolean) {
        val audio = settingsState.value.audio
        val go: suspend () -> Unit = { if (next) local.next() else local.previous() }
        if (audio.fadeOutEnabled && audio.fadeOnSkip && state.value.isPlaying) {
            // Capped at 2 s so skipping stays snappy; the full duration is for pausing.
            startFadeOutThen(minOf(audio.fadeOutSeconds * 1000L, 2_000L)) {
                go()
                startFadeIn()
            }
        } else {
            go()
            if (audio.fadeOnSkip) startFadeIn()
        }
    }

    private suspend fun rampVolume(from: Float, to: Float, durationMs: Long) {
        if (durationMs <= 0) {
            runCatching { local.setVolume(to) }
            return
        }
        val steps = 30
        for (i in 1..steps) {
            runCatching { local.setVolume(from + (to - from) * i / steps) }
            delay(durationMs / steps)
        }
    }

    private suspend fun restoreFullVolume() {
        withContext(NonCancellable) {
            if (route() == Route.Local) runCatching { local.setVolume(1f) }
        }
    }

    init {
        // A song that starts by itself (queue advance) fades in too — unless Crossfade/AutoMix
        // is carrying the change, which would fight the ramp.
        var lastUri: String? = null
        var seenTrack = false
        scope.launch {
            state.collect { s ->
                val uri = s.track?.uri
                val advanced = seenTrack && lastUri != null && uri != null && uri != lastUri
                lastUri = uri
                seenTrack = true
                if (advanced && s.isPlaying && settingsState.value.transition == TransitionMode.Off) {
                    startFadeIn()
                }
            }
        }
    }

    init {
        // Intro/outro skipping: on a song's start, jump over its intro once; approaching its
        // outro from below moves on to the next song. A manual seek that lands inside the
        // outro disarms it until the position comes back under the outro point, so seeking is
        // always respected. Per-song settings win over the global defaults; either switch
        // turned off disables its half without forgetting the saved values.
        var currentUri: String? = null
        var introAppliedFor: String? = null
        var outroArmed = true
        var lastPositionMs = 0L
        scope.launch {
            while (isActive) {
                val s = state.value
                val uri = s.track?.uri
                val duration = s.track?.durationMs ?: 0L
                if (uri != currentUri) {
                    currentUri = uri
                    introAppliedFor = null
                    outroArmed = true
                    lastPositionMs = 0L
                }
                if (s.isPlaying && uri != null && duration > 0 && route() == Route.Local) {
                    val settings = settingsState.value
                    val saved = skipSegmentsState.value[uri]
                    val introMs = when {
                        !settings.skipIntroEnabled -> 0L
                        saved != null -> saved.introMs
                        else -> settings.defaultIntroSeconds * 1000L
                    }
                    val outroStartMs = when {
                        !settings.skipOutroEnabled -> 0L
                        saved != null -> saved.outroStartMs
                        settings.defaultOutroSeconds > 0 -> duration - settings.defaultOutroSeconds * 1000L
                        else -> 0L
                    }
                    val pos = s.estimatedPosition(clock.now())
                    if (introMs > 0 && introAppliedFor != uri && pos < introMs && introMs < duration - 1000) {
                        introAppliedFor = uri
                        seekTo(introMs)
                    }
                    if (outroStartMs > introMs + 3000 && outroStartMs < duration - 500) {
                        if (pos < outroStartMs) {
                            outroArmed = true
                        } else if (outroArmed && lastPositionMs < outroStartMs) {
                            outroArmed = false
                            // Respect every manual seek: a jump forward of seconds is one, and so
                            // is landing in the outro shortly after seeking. Only continuous
                            // playing (small steps between polls) moves on to the next song.
                            val seekedRecently = System.currentTimeMillis() - lastSeekAtEpochMs < SEEK_GRACE_MS
                            if (!seekedRecently && pos - lastPositionMs <= SEEK_GRACE_MS) next()
                        }
                    }
                    lastPositionMs = pos
                }
                delay(250)
            }
        }
    }

    private suspend fun pauseNow() {
        runCatching {
            when (route()) {
                Route.Local -> local.pause()
                Route.Remote -> remote.pause()
                Route.None -> Unit
                Route.Connect -> connectRepository.pause()
            }
        }
    }
}
private const val SEEK_FOOT_MS = 1_200L

/** How fresh a manual seek must be to disarm the outro skip, and the largest step that still counts as playing. */
private const val SEEK_GRACE_MS = 1_500L
private const val SLEEP_FADE_MS = 30_000L
private const val END_OF_TRACK_FADE_MS = 10_000L
private const val END_OF_ALBUM_SHORT_FADE_MS = 2_000L
private const val AB_LOOP_GUARD_MS = 200L
