package com.spotineil.core.data.panel

import android.content.Context
import android.os.Build
import com.spotineil.core.common.ApplicationScope
import com.spotineil.core.model.PartyRecap
import com.spotineil.core.model.PlayableMedia
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** This phone's place in a Listen Party room (the songs themselves live in Room/queue). */
data class PartyRoomState(
    val code: String,
    val isHost: Boolean,
    val name: String,
    val members: List<PartyMember> = emptyList(),
    val memberCount: Int = 0,
)

/** A party this phone created earlier, kept only so the host can rejoin it without typing the code. */
data class HostedParty(val code: String, val name: String)

/** One public party in the discoverable list, with its current song decoded. */
data class PartyPublicSeen(
    val code: String,
    val name: String,
    val memberCount: Int,
    val theme: String,
    val isPlaying: Boolean,
    val current: PlayableMedia?,
)

/** One guest request with its song (or requested look) already decoded. */
data class PartyRequestSeen(
    val id: String,
    val name: String,
    val media: PlayableMedia?,
    val status: String,
    val mine: Boolean,
    /** song or theme. */
    val kind: String = "song",
    /** The requested party theme key, set when [kind] is theme. */
    val theme: String? = null,
)

/** A room snapshot with its songs decoded, ready to play on this phone. */
data class PartySeen(
    val code: String,
    val name: String,
    val youAreHost: Boolean,
    val tracks: List<PlayableMedia>,
    val currentIndex: Int,
    val positionMs: Long,
    val isPlaying: Boolean,
    /** When the host last reported, on the panel's clock. */
    val serverTime: Long,
    /** The panel's clock at the answer. */
    val serverNow: Long,
    /** This phone's clock when the answer arrived (for the projection). */
    val receivedAt: Long,
    val members: List<PartyMember>,
    val memberCount: Int,
    val hostPresent: Boolean,
    val requireApproval: Boolean,
    val theme: String,
    val isPublic: Boolean,
    /** The host chose the room's music video over the song's cover; every phone follows it. */
    val video: Boolean = false,
    val messages: List<PartyMessage>,
    val requests: List<PartyRequestSeen>,
    /** True for a guest when the host turned approval off: this phone may drive the room. */
    val canControl: Boolean = false,
    /** The panel revision this snapshot carried (0 when the panel sends none). */
    val revision: Int = 0,
    /** Votes on upcoming songs, keyed by media id. */
    val votes: Map<String, PartyVote> = emptyMap(),
    /** True when the panel sent a votes array (an older panel hides the vote button). */
    val hasVotes: Boolean = false,
    /** Who added each queued song, parallel to [tracks]; null entries when unknown. */
    val addedBy: List<String?> = emptyList(),
) {
    val current: PlayableMedia? get() = tracks.getOrNull(currentIndex)

    /** The name of who added the song at [index], or null when unknown. */
    fun addedByName(index: Int): String? = addedBy.getOrNull(index)

    /** Where the room is right now (or at [now]) — what a guest should be playing. */
    fun projection(now: Long): PartyProjection = projectParty(
        tracks = tracks,
        currentIndex = currentIndex,
        positionMs = positionMs,
        isPlaying = isPlaying,
        serverTime = serverTime,
        serverNow = serverNow,
        receivedAt = receivedAt,
        clientNow = now,
    )
}

/** How a join attempt ended, so the screen can say which. */
enum class PartyJoinResult { Ok, NotFound, Full, Failed, NeedsSignIn }

/**
 * Listen Party: one phone (the host) plays music, friends with the room code hear the same
 * thing on their phones. The songs, the playback state and (while the room lives) the chat and
 * song requests live on the panel. Membership itself is memory-only: leaving (Back, Home, or
 * closing the app) forgets a guest's room at once, so a guest types the code again next time;
 * a host keeps only a shortcut to their own party and rejoins from the setup screen with no
 * code. The room keeps its own timeline, so the party plays on when the host leaves. Nothing
 * here is needed for playback: when no room is joined, the app is unchanged.
 */
@Singleton
class PartyRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val client: PanelClient,
    private val panel: PanelRepository,
    private val json: Json,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val prefs = context.getSharedPreferences("listen_party", Context.MODE_PRIVATE)

    /** Chat ids this phone sent, so its own bubbles show even if the panel omits `mine`. */
    private val sentMessages = java.util.Collections.synchronizedSet(HashSet<String>())

    init {
        // Older builds saved the active room itself, so a restart rejoined automatically.
        // Membership is memory-only now: a guest starts at setup (asked for the code again),
        // while a host keeps only the shortcut to their own party.
        val legacyCode = prefs.getString(KEY_CODE, null)
        if (legacyCode != null) {
            if (prefs.getBoolean(KEY_HOST, false)) {
                prefs.edit()
                    .putString(KEY_HOST_CODE, legacyCode)
                    .putString(KEY_HOST_NAME, prefs.getString(KEY_NAME, "").orEmpty())
                    .apply()
            }
            prefs.edit().remove(KEY_CODE).remove(KEY_HOST).remove(KEY_NAME).apply()
        }
    }

    /** The room this phone is a member of right now. Memory-only; never restored on cold start. */
    private val _room = MutableStateFlow<PartyRoomState?>(null)
    val room: StateFlow<PartyRoomState?> = _room.asStateFlow()

    /** The latest room snapshot, for the party screen. Null until the first poll after joining. */
    private val _live = MutableStateFlow<PartySeen?>(null)
    val live: StateFlow<PartySeen?> = _live.asStateFlow()

    /** A party this phone created and left; kept so the setup screen can offer one-tap rejoin. */
    private val _hosted = MutableStateFlow(
        prefs.getString(KEY_HOST_CODE, null)?.let { code ->
            HostedParty(code, prefs.getString(KEY_HOST_NAME, "").orEmpty())
        },
    )
    val hosted: StateFlow<HostedParty?> = _hosted.asStateFlow()

    /** Fires once when the joined room ends on the panel, so the screen can say so. */
    private val _ended = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val ended: SharedFlow<Unit> = _ended.asSharedFlow()

    /** The recap of the party that just ended, when the panel sent one (old panel: stays null). */
    private val _recap = MutableStateFlow<PartyRecap?>(null)
    val recap: StateFlow<PartyRecap?> = _recap.asStateFlow()

    /** Dismisses the recap screen. */
    fun clearRecap() {
        _recap.value = null
    }

    /** Asks the sync loop to run right now instead of at the next poll (queue edits, controls). */
    private val _syncRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val syncRequests: SharedFlow<Unit> = _syncRequests.asSharedFlow()

    fun requestSync() {
        _syncRequests.tryEmit(Unit)
    }

    /**
     * Whether this phone's player is currently the party's. PartySync turns it off when the
     * phone starts playing its own song; joining, rejoining, or opening the party screen
     * turns it back on, and the room's current song is adopted then.
     */
    private val _partyAudioActive = MutableStateFlow(false)
    val partyAudioActive: StateFlow<Boolean> = _partyAudioActive.asStateFlow()

    /** Fires when party audio switches back on, so the sync loop adopts the room at once. */
    private val _partyAudioOn = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val partyAudioOn: SharedFlow<Unit> = _partyAudioOn.asSharedFlow()

    fun setPartyAudioActive(active: Boolean) {
        val was = _partyAudioActive.value
        _partyAudioActive.value = active
        if (active && !was) _partyAudioOn.tryEmit(Unit)
    }

    /**
     * Snapshots that arrived over the room socket, already folded in (older revisions dropped).
     * PartySync runs a sync round on each; when the socket is down this stays silent and the
     * REST poll carries the room instead.
     */
    private val _socketSnapshots = MutableSharedFlow<PartySeen>(extraBufferCapacity = 4)
    val socketSnapshots: SharedFlow<PartySeen> = _socketSnapshots.asSharedFlow()

    /** Whether the room socket is connected right now (its reconnection runs in the background). */
    private val _socketConnected = MutableStateFlow(false)
    val socketConnected: StateFlow<Boolean> = _socketConnected.asStateFlow()

    // The newest panel revision applied for the current room. Guarded by snapshotLock because
    // socket callbacks arrive on OkHttp threads while polls fold in on IO threads.
    private val snapshotLock = Any()
    private var lastRevisionCode: String? = null
    private var lastRevision = -1

    private var socketJob: Job? = null

    @Volatile
    private var socketHandle: PartySocketHandle? = null

    @Volatile
    private var socketCode: String? = null

    @Volatile
    private var lastWakeAtMs = 0L

    /**
     * Starts waking the Render party service so it is up before anyone creates or joins.
     * Fire-and-forget and throttled: opening the party screen asks once a minute at most,
     * and the call itself never blocks or errors the screen.
     */
    fun wakeUp() {
        if (!client.isConfigured) return
        val now = System.currentTimeMillis()
        if (now - lastWakeAtMs < WAKE_THROTTLE_MS) return
        lastWakeAtMs = now
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { client.wakeParty() } }
        }
    }

    /**
     * The party screen is on screen again: party audio is on, and the sync loop must adopt
     * the room on its next round even if the flag was already marked active (joining sets it
     * before the screen appears, which used to leave a personal song playing over the party).
     */
    fun requestPartyAudioAdopt() {
        _partyAudioActive.value = true
        _partyAudioOn.tryEmit(Unit)
    }

    fun isHost(): Boolean = _room.value?.isHost == true

    /**
     * The name this phone shows in a party (chat bubbles, the member list, requests). A name
     * the person typed here wins; otherwise the Google account's name, then the part of the
     * email before the @, then the phone model. Saved on this phone only.
     */
    fun memberName(): String {
        val custom = prefs.getString(KEY_DISPLAY_NAME, null)?.trim()?.takeIf { it.isNotEmpty() }
        if (custom != null) return custom
        val account = panel.account.value
        if (!account?.name.isNullOrBlank()) return account.name.orEmpty()
        val emailName = account?.email?.substringBefore("@")?.trim()?.takeIf { it.isNotEmpty() }
        if (emailName != null) return emailName
        return Build.MODEL?.takeIf { it.isNotBlank() } ?: "This phone"
    }

    /** Saves the person's own party name (blank clears it, back to the Google account name). */
    fun setDisplayName(name: String) {
        val clean = name.trim().take(40)
        prefs.edit().apply {
            if (clean.isEmpty()) remove(KEY_DISPLAY_NAME) else putString(KEY_DISPLAY_NAME, clean)
        }.apply()
    }

    /**
     * Renames this phone in the room it is in: saves the name, then re-joins so the panel
     * updates the member row (new chat bubbles use the new name straight away).
     */
    suspend fun rename(name: String): Boolean = withContext(Dispatchers.IO) {
        setDisplayName(name)
        val code = _room.value?.code ?: return@withContext true
        when (val answer = client.joinParty(panel.deviceId, code, memberName())) {
            is PartyJoinAnswer.Joined -> {
                applySnapshot(answer.snapshot)
                true
            }
            else -> false
        }
    }

    /**
     * Starts a room from [tracks] (the host's queue). False when the panel cannot be reached,
     * including when nobody is signed in with Google (parties need a Google account).
     */
    suspend fun create(
        name: String,
        tracks: List<PlayableMedia>,
        isPlaying: Boolean,
        positionMs: Long,
        isPublic: Boolean = false,
    ): Boolean =
        withContext(Dispatchers.IO) {
            if (!panel.isConfigured || panel.isBanned()) return@withContext false
            if (panel.account.value == null) return@withContext false
            val displayName = memberName()
            val snapshot = client.createParty(
                panel.deviceId, name, encode(tracks), isPlaying, positionMs, isPublic, displayName,
            ) ?: return@withContext false
            // Older panels use the account name for the host member; re-joining with our name
            // updates it there too (the join route rewrites the member's name).
            val named = (client.joinParty(panel.deviceId, snapshot.code, displayName)
                as? PartyJoinAnswer.Joined)?.snapshot
            remember(named ?: snapshot)
            true
        }

    /**
     * The public parties anyone can join. Null when the panel does not have the route yet
     * (or cannot be reached), so the setup screen hides the section instead of looking broken.
     */
    suspend fun publicRooms(): List<PartyPublicSeen>? = withContext(Dispatchers.IO) {
        if (!panel.isConfigured || panel.isBanned()) return@withContext null
        client.publicParties(panel.deviceId)?.map { room ->
            PartyPublicSeen(
                code = room.code,
                name = room.name,
                memberCount = room.memberCount,
                theme = room.theme,
                isPlaying = room.isPlaying,
                current = room.track?.let { decodeTrack(it) },
            )
        }
    }

    /** Joins a room by code, or comes back as its host when this is the host's phone. */
    suspend fun join(code: String): PartyJoinResult = withContext(Dispatchers.IO) {
        if (!panel.isConfigured || panel.isBanned()) return@withContext PartyJoinResult.Failed
        // Listen Party is Google-only: a guest device row is not enough to be in a room.
        if (panel.account.value == null) return@withContext PartyJoinResult.NeedsSignIn
        val clean = code.trim().uppercase().filter { it.isLetterOrDigit() }
        if (clean.length < 4) return@withContext PartyJoinResult.NotFound
        when (val answer = client.joinParty(panel.deviceId, clean, memberName())) {
            is PartyJoinAnswer.Joined -> {
                remember(answer.snapshot)
                PartyJoinResult.Ok
            }
            PartyJoinAnswer.NotFound -> PartyJoinResult.NotFound
            PartyJoinAnswer.Full -> PartyJoinResult.Full
            PartyJoinAnswer.Failed -> PartyJoinResult.Failed
        }
    }

    /**
     * The room as it is now, songs decoded. Null (and the local room forgotten) when the room
     * has ended. Being in the room is refreshed by the call itself on the panel side.
     */
    suspend fun poll(): PartySeen? = withContext(Dispatchers.IO) {
        val roomCode = _room.value?.code ?: return@withContext null
        when (val answer = client.pollParty(panel.deviceId, roomCode)) {
            is com.spotineil.core.data.panel.PartyPollAnswer.Live -> {
                // Left the room while this poll was in flight: the answer is stale.
                if (_room.value?.code != roomCode) return@withContext null
                applySnapshot(answer.snapshot)
            }
            com.spotineil.core.data.panel.PartyPollAnswer.Gone -> {
                if (_room.value?.code == roomCode) {
                    val wasHost = _room.value?.isHost == true
                    clearActive()
                    if (wasHost) clearShortcut()
                    // The room is gone (ended or swept): the panel may hold its recap (404 on old panel).
                    _recap.value = runCatching { client.partyRecap(panel.deviceId, roomCode) }.getOrNull()
                    _ended.tryEmit(Unit)
                }
                null
            }
            // A dropped poll must not throw the party away: the room keeps its own timeline.
            com.spotineil.core.data.panel.PartyPollAnswer.Failed -> {
                if (_room.value?.code == roomCode) _live.value else null
            }
        }
    }

    /** The host's progress report. False when it did not land (offline, banned, no room). */
    suspend fun pushState(currentIndex: Int, isPlaying: Boolean, positionMs: Long): Boolean =
        withContext(Dispatchers.IO) {
            val code = _room.value?.code ?: return@withContext false
            client.pushPartyState(panel.deviceId, code, currentIndex, isPlaying, positionMs) != null
        }

    /** Replaces the room's song list with the host's queue snapshot. False when it did not land. */
    suspend fun replaceTracks(tracks: List<PlayableMedia>): Boolean = withContext(Dispatchers.IO) {
        val code = _room.value?.code ?: return@withContext false
        client.replacePartyTracks(panel.deviceId, code, encode(tracks))
    }

    /**
     * Adds one song to the end of the room's list. The host uses it for their own picks; a
     * guest may use it only when approval is off (the panel then allows the write).
     */
    suspend fun appendTrack(media: PlayableMedia): Boolean = withContext(Dispatchers.IO) {
        val code = _room.value?.code ?: return@withContext false
        client.appendPartyTrack(panel.deviceId, code, encode(listOf(media)).firstOrNull().orEmpty())
    }

    /** Host only: the approval rule, the room's look, its name, who can find it and video mode. */
    suspend fun updateSettings(
        requireApproval: Boolean? = null,
        theme: String? = null,
        name: String? = null,
        isPublic: Boolean? = null,
        video: Boolean? = null,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val code = _room.value?.code ?: return@withContext false
            val ok = client.updatePartySettings(panel.deviceId, code, requireApproval, theme, name, isPublic, video)
            if (ok) poll()
            ok
        }

    /** Sends chat, optionally as a reply to [replyTo]. False means the panel refused. */
    suspend fun sendMessage(text: String, replyTo: String? = null): Boolean = withContext(Dispatchers.IO) {
        val code = _room.value?.code ?: return@withContext false
        val clean = text.trim().take(MAX_MESSAGE)
        if (clean.isEmpty()) return@withContext false
        val clientId = UUID.randomUUID().toString()
        sentMessages += clientId
        val ok = client.sendPartyMessage(panel.deviceId, code, clean, clientId, replyTo)
        if (ok) poll()
        ok
    }

    /**
     * "Want this next": sends the opposite of this phone's vote on [mediaId]. False when the
     * panel refused it (the song is not upcoming) or does not support votes yet.
     */
    suspend fun toggleVote(mediaId: String): Boolean = withContext(Dispatchers.IO) {
        val code = _room.value?.code ?: return@withContext false
        val current = _live.value ?: return@withContext false
        if (!current.hasVotes) return@withContext false
        val mine = current.votes[mediaId]?.mine == true
        val snapshot = client.votePartyTrack(panel.deviceId, code, mediaId, !mine) ?: return@withContext false
        if (_room.value?.code == code) applySnapshot(snapshot)
        true
    }

    /** A guest asks for a song; the panel adds it straight away when approval is off. */
    suspend fun requestTrack(media: PlayableMedia): Boolean = withContext(Dispatchers.IO) {
        val code = _room.value?.code ?: return@withContext false
        val track = encode(listOf(media)).firstOrNull() ?: return@withContext false
        val ok = client.sendPartyRequest(panel.deviceId, code, track)
        if (ok) poll()
        ok
    }

    /** A guest asks the host for a party look; the panel applies it when the host approves. */
    suspend fun requestTheme(theme: String): Boolean = withContext(Dispatchers.IO) {
        val code = _room.value?.code ?: return@withContext false
        val ok = client.sendPartyThemeRequest(panel.deviceId, code, theme)
        if (ok) poll()
        ok
    }

    /** Host only: approve (adds the song at the end of the queue) or decline a request. */
    suspend fun decideRequest(id: String, approve: Boolean): Boolean = withContext(Dispatchers.IO) {
        val code = _room.value?.code ?: return@withContext false
        val ok = client.decidePartyRequest(panel.deviceId, code, id, approve)
        if (ok) poll()
        ok
    }

    /**
     * Leaves the room without ending it. Local membership goes at once, so the screen can
     * close; the panel is told in the background and this phone drops out of the member list.
     * The party keeps playing for everyone else. A host keeps their shortcut (to rejoin with
     * no code); a guest forgets the room and types the code again next time.
     */
    fun leave() {
        val room = _room.value ?: return
        if (room.isHost) saveShortcut(room.code, room.name)
        clearActive()
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { client.leavePartyRoom(panel.deviceId, room.code) } }
        }
    }

    /** Host only: ends the room for everyone. False when the panel could not be reached. */
    suspend fun end(): Boolean = withContext(Dispatchers.IO) {
        val room = _room.value ?: return@withContext false
        if (!room.isHost) return@withContext false
        val ok = runCatching { client.endParty(panel.deviceId, room.code) }.getOrDefault(false)
        if (ok) {
            clearActive()
            clearShortcut()
            // The panel saves the recap inside the DELETE; fetch it now for the recap screen.
            _recap.value = runCatching { client.partyRecap(panel.deviceId, room.code) }.getOrNull()
        }
        ok
    }

    /** Drops the remembered hosted party (its room is gone). */
    fun forgetHosted() = clearShortcut()

    private fun remember(snapshot: PartySnapshot) {
        // Joining or creating puts this phone's player on the party right away (through the
        // setter, so the sync loop hears the switch-on and adopts the room — a direct value
        // assignment here silently skipped the adopt and left personal playback running).
        setPartyAudioActive(true)
        _recap.value = null
        applySnapshot(snapshot)
        // Live updates from here on; the REST poll stays as the fallback whenever the
        // socket is down. Subscribing never joins — the join above already did.
        subscribeSocket(snapshot.code)
    }

    /**
     * Folds one panel answer into the live state, the room state and the saved room. A stale
     * answer (older revision than the last one applied) leaves the fresher state alone and
     * hands that back instead, so a poll overtaken by a socket broadcast still syncs with
     * the newest room.
     */
    private fun applySnapshot(snapshot: PartySnapshot): PartySeen =
        foldSnapshot(snapshot) ?: _live.value ?: snapshot.toSeen()

    /** The fold itself; null when the snapshot was dropped as older than the last applied. */
    private fun foldSnapshot(snapshot: PartySnapshot): PartySeen? {
        synchronized(snapshotLock) {
            if (
                snapshot.code == lastRevisionCode && _live.value != null &&
                isOlderPartyRevision(snapshot.revision, lastRevision)
            ) {
                return null
            }
            val seen = snapshot.toSeen()
            _live.value = seen
            _room.value = PartyRoomState(
                code = snapshot.code,
                isHost = snapshot.youAreHost,
                name = snapshot.name,
                members = seen.members,
                memberCount = seen.memberCount,
            )
            // Only the host's shortcut is remembered across restarts; membership never is.
            if (snapshot.youAreHost) saveShortcut(snapshot.code, snapshot.name)
            if (snapshot.code != lastRevisionCode) {
                lastRevisionCode = snapshot.code
                lastRevision = -1
            }
            if (snapshot.revision > lastRevision) lastRevision = snapshot.revision
            return seen
        }
    }

    /**
     * Keeps the room socket open with reconnect backoff (1, 2, 4, 8 s, then every 15 s) for
     * as long as this phone is in the room. While it is down PartySync polls REST as before,
     * and the service's pings refresh this phone's presence while it is up, so no polls are
     * needed for the member list or the empty-room sweep. A blank socket URL (or an
     * unconfigured panel) ends the loop at once: polling only.
     */
    private fun subscribeSocket(code: String) {
        if (socketCode == code && socketJob?.isActive == true) return
        stopSocket()
        socketCode = code
        val backoffMs = java.util.concurrent.atomic.AtomicLong(SOCKET_BACKOFF_START_MS)
        socketJob = scope.launch {
            while (isActive && _room.value?.code == code) {
                val closed = CompletableDeferred<Unit>()
                val handle = client.openPartySocket(
                    panel.deviceId,
                    code,
                    onOpen = {
                        _socketConnected.value = true
                        backoffMs.set(SOCKET_BACKOFF_START_MS)
                    },
                    onSnapshot = { snap ->
                        if (snap.code == code && _room.value?.code == code) {
                            foldSnapshot(snap)?.let { _socketSnapshots.tryEmit(it) }
                        }
                    },
                    onClosed = {
                        _socketConnected.value = false
                        closed.complete(Unit)
                    },
                ) ?: break
                socketHandle = handle
                closed.await()
                socketHandle = null
                _socketConnected.value = false
                if (!isActive || _room.value?.code != code) break
                delay(backoffMs.get())
                backoffMs.updateAndGet { (it * 2).coerceAtMost(SOCKET_BACKOFF_MAX_MS) }
            }
            _socketConnected.value = false
        }
    }

    private fun stopSocket() {
        socketJob?.cancel()
        socketJob = null
        socketHandle?.close()
        socketHandle = null
        socketCode = null
        _socketConnected.value = false
    }

    private fun saveShortcut(code: String, name: String) {
        _hosted.value = HostedParty(code, name)
        prefs.edit().putString(KEY_HOST_CODE, code).putString(KEY_HOST_NAME, name).apply()
    }

    private fun clearShortcut() {
        _hosted.value = null
        prefs.edit().remove(KEY_HOST_CODE).remove(KEY_HOST_NAME).apply()
    }

    private fun clearActive() {
        _live.value = null
        _room.value = null
        _partyAudioActive.value = false
        sentMessages.clear()
        stopSocket()
        synchronized(snapshotLock) {
            lastRevisionCode = null
            lastRevision = -1
        }
    }

    private fun PartySnapshot.toSeen(): PartySeen {
        val decoded = decode(tracks)
        return PartySeen(
            code = code,
            name = name,
            youAreHost = youAreHost,
            tracks = decoded,
            currentIndex = currentIndex.coerceIn(0, (decoded.size - 1).coerceAtLeast(0)),
            positionMs = positionMs,
            isPlaying = isPlaying,
            serverTime = serverTime,
            serverNow = serverNow,
            receivedAt = System.currentTimeMillis(),
            members = memberNames.ifEmpty { members.map { PartyMember(it, false) } },
            memberCount = memberCount.coerceAtLeast(members.size),
            hostPresent = hostPresent,
            requireApproval = requireApproval,
            theme = theme,
            isPublic = isPublic,
            video = video,
            messages = messages.map { message ->
                if (!message.mine && message.clientId != null && message.clientId in sentMessages) {
                    message.copy(mine = true)
                } else {
                    message
                }
            },
            requests = requests.map {
                PartyRequestSeen(
                    id = it.id,
                    name = it.name,
                    media = decodeTrack(it.track),
                    status = it.status,
                    mine = it.mine,
                    kind = it.kind,
                    theme = it.theme,
                )
            },
            canControl = canControl,
            revision = revision,
            votes = votes.associateBy { it.mediaId },
            hasVotes = hasVotes,
            addedBy = addedBy,
        )
    }

    private fun encode(tracks: List<PlayableMedia>): List<String> =
        tracks.map { json.encodeToString(PlayableMedia.serializer(), it) }

    private fun decode(tracks: List<String>): List<PlayableMedia> =
        tracks.mapNotNull { decodeTrack(it) }

    private fun decodeTrack(track: String): PlayableMedia? =
        runCatching { json.decodeFromString(PlayableMedia.serializer(), track) }.getOrNull()
            // Songs come from other people's phones: only stream addresses, never a local file or content:// path.
            ?.takeIf { it.uri.startsWith("ytmusic:") || it.uri.startsWith("http") }

    private companion object {
        // Legacy active-room keys (migrated away on start; see the init block).
        const val KEY_CODE = "code"
        const val KEY_HOST = "is_host"
        const val KEY_NAME = "name"
        const val KEY_HOST_CODE = "host_code"
        const val KEY_HOST_NAME = "host_name"
        const val KEY_DISPLAY_NAME = "display_name"
        const val MAX_MESSAGE = 300
        const val WAKE_THROTTLE_MS = 60_000L
        const val SOCKET_BACKOFF_START_MS = 1_000L
        const val SOCKET_BACKOFF_MAX_MS = 15_000L
    }
}
