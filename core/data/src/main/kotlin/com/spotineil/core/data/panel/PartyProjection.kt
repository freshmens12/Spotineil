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
