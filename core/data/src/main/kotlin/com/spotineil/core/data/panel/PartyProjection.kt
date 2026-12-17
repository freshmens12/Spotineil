package com.spotineil.core.data.panel

import com.spotineil.core.model.PlayableMedia

/** Where a party room is at one moment: which song, and how far into it. */
data class PartyProjection(val index: Int, val positionMs: Long)

/**
 * Works out the room's song and position for a guest at [clientNow]. The panel stores the host's
 * last report ([serverTime] and [positionMs]) and its own clock ([serverNow]); the elapsed time
 * since that report is added on, so the party keeps moving when the host closes the app. The
 * server clock is used rather than the phone's, so a phone with a wrong clock does not seek
 * constantly. A song of unknown length (a live stream) stops the walk, as there is no way to
 * know when it ends.
 */
fun projectParty(
    tracks: List<PlayableMedia>,
    currentIndex: Int,
    positionMs: Long,
    isPlaying: Boolean,
    serverTime: Long,
    serverNow: Long,
    receivedAt: Long,
    clientNow: Long,
): PartyProjection {
    if (tracks.isEmpty()) return PartyProjection(0, 0L)
    var index = currentIndex.coerceIn(0, tracks.lastIndex)
    var position = positionMs.coerceAtLeast(0L)
    if (isPlaying) {
        val alreadyPlayed = (serverNow - serverTime).coerceAtLeast(0L)
        val sinceReceived = (clientNow - receivedAt).coerceAtLeast(0L)
        position += alreadyPlayed + sinceReceived
    }
    while (index < tracks.lastIndex) {
        val length = tracks[index].durationMs
        if (length <= 0L || position < length) break
        position -= length
        index += 1
    }
    val lastLength = tracks[index].durationMs
    if (lastLength > 0L) position = position.coerceAtMost(lastLength)
    return PartyProjection(index, position)
}

/** What a guest's player should do about the room timeline on one sync round. */
enum class PartyFollowDecision {
    /** Local player is on the projected song (or has none): normal drift correction. */
    FollowProjection,

    /**
     * Local player already moved past the projection — a natural track advance the
     * projection hasn't caught up with (metadata durations are never exact, and a song
     * of unknown length stops the walk entirely). Accept it instead of yanking the
     * guest back to the projected song.
     */
    AcceptLocalAhead,

    /** Local player is behind the projection: switch forward to the room's song. */
    SwitchForward,
}

fun partyFollowDecision(localIndex: Int, projectionIndex: Int): PartyFollowDecision = when {
    localIndex < 0 -> PartyFollowDecision.FollowProjection
    localIndex > projectionIndex -> PartyFollowDecision.AcceptLocalAhead
    localIndex < projectionIndex -> PartyFollowDecision.SwitchForward
    else -> PartyFollowDecision.FollowProjection
}

/**
 * True when a snapshot must be dropped as stale: the panel already sent a newer revision
 * and this one arrived late (socket broadcasts can overtake a poll answer, or each other).
 * A revision of 0 means the panel sent none (older panel) and always applies, as does the
 * first snapshot of a room ([lastAppliedRevision] -1). An equal revision still applies —
 * it is the same room state seen again, and applying it is harmless.
 */
fun isOlderPartyRevision(incomingRevision: Int, lastAppliedRevision: Int): Boolean =
    incomingRevision > 0 && lastAppliedRevision >= 0 && incomingRevision < lastAppliedRevision

/** The most often a playing host re-reports the same song and play state. */
const val HOST_PUSH_MIN_INTERVAL_MS = 1_000L

/**
 * Whether the host (or an open-control guest) should push state now: immediately when the
 * song or the play state changed (play, pause, seek onto another song), then at most once a
 * second while the same song keeps playing. A paused, unchanged state is never re-pushed —
 * with the socket broadcasting every accepted push back to the host's own phone, re-pushing
 * an unchanged state would loop.
 */
fun shouldPushPartyState(
    lastIndex: Int,
    lastIsPlaying: Boolean,
    lastPushAtMs: Long,
    nowMs: Long,
    index: Int,
    isPlaying: Boolean,
    minIntervalMs: Long = HOST_PUSH_MIN_INTERVAL_MS,
): Boolean = when {
    lastPushAtMs < 0L -> true
    index != lastIndex || isPlaying != lastIsPlaying -> true
    isPlaying && nowMs - lastPushAtMs >= minIntervalMs -> true
    else -> false
}
