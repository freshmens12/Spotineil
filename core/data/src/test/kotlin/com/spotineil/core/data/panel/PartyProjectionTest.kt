package com.spotineil.core.data.panel

import com.spotineil.core.model.PlayableMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyProjectionTest {

    private fun song(id: String, durationMs: Long) = PlayableMedia(
        mediaId = id,
        uri = "ytmusic://$id",
        title = id,
        artist = "artist",
        durationMs = durationMs,
    )

    private val tracks = listOf(song("a", 60_000), song("b", 120_000), song("c", 90_000))

    @Test
    fun `advances within the current song`() {
        val at = projectParty(tracks, 0, 5_000, true, 1_000_000, 1_001_000, 9_000_000, 9_003_000)
        assertEquals(0, at.index)
        assertEquals(9_000, at.positionMs)
    }

    @Test
    fun `walks into the next songs when the current one ends`() {
        // 70 s into the room: 60 s of song a, 10 s into song b.
        val at = projectParty(tracks, 0, 0, true, 1_000_000, 1_000_000, 5_000, 75_000)
        assertEquals(1, at.index)
        assertEquals(10_000, at.positionMs)
    }

    @Test
    fun `stops at the end of the last song instead of running past it`() {
        val at = projectParty(tracks, 2, 0, true, 1_000_000, 1_000_000, 5_000, 500_000)
        assertEquals(2, at.index)
        assertEquals(90_000, at.positionMs)
    }

    @Test
    fun `a paused room does not move`() {
        val at = projectParty(tracks, 1, 42_000, false, 1_000_000, 1_100_000, 5_000, 900_000)
        assertEquals(1, at.index)
        assertEquals(42_000, at.positionMs)
    }

    @Test
    fun `the panel clock is used, not the phone's`() {
        // The answer says 10 s had passed server-side and the phone waited 2 s before computing.
        val at = projectParty(tracks, 0, 1_000, true, 1_000_000, 1_010_000, 5_000, 7_000)
        assertEquals(0, at.index)
        assertEquals(13_000, at.positionMs)
    }

    @Test
    fun `a song of unknown length is not skipped`() {
        val live = listOf(song("live", 0), song("next", 60_000))
        val at = projectParty(live, 0, 10_000, true, 1_000_000, 1_000_000, 5_000, 600_000)
        assertEquals(0, at.index)
        assertEquals(605_000, at.positionMs)
    }

    @Test
    fun `an empty room lands at zero`() {
        val at = projectParty(emptyList(), 3, 500, true, 1_000, 1_000, 5_000, 9_000)
        assertEquals(0, at.index)
        assertEquals(0, at.positionMs)
    }

    @Test
    fun `a host index past the queue is clamped`() {
        val at = projectParty(tracks, 99, 1_000, false, 1_000, 1_000, 5_000, 5_000)
        assertEquals(2, at.index)
        assertTrue(at.positionMs <= 90_000)
    }

    @Test
    fun `same song local and projected follows the projection`() {
        assertEquals(PartyFollowDecision.FollowProjection, partyFollowDecision(1, 1))
        assertEquals(PartyFollowDecision.FollowProjection, partyFollowDecision(-1, 1))
    }

    @Test
    fun `local player ahead of the projection is accepted, not yanked back`() {
        // The stream ended a few seconds before the metadata duration did.
        assertEquals(PartyFollowDecision.AcceptLocalAhead, partyFollowDecision(2, 1))
        // A song of unknown length stops the walk at 0 while the player moved on.
        assertEquals(PartyFollowDecision.AcceptLocalAhead, partyFollowDecision(1, 0))
    }

    @Test
    fun `local player behind the projection switches forward`() {
        assertEquals(PartyFollowDecision.SwitchForward, partyFollowDecision(0, 2))
    }

    @Test
    fun `host absent for three songs still walks the whole queue`() {
        // Host reported song a at 0, then left. Ten minutes later the room is in song c.
        val at = projectParty(tracks, 0, 0, true, 1_000_000, 1_600_000, 5_000, 5_000)
        assertTrue(at.index == 2 && at.positionMs <= 90_000)
    }

    @Test
    fun `an older socket revision than the last applied is dropped`() {
        assertTrue(isOlderPartyRevision(3, 5))
        assertTrue(isOlderPartyRevision(1, 2))
    }

    @Test
    fun `newer and equal revisions still apply`() {
        // Equal is the same room state seen again (a poll after a broadcast): harmless to apply.
        assertFalse(isOlderPartyRevision(5, 5))
        assertFalse(isOlderPartyRevision(6, 5))
    }

    @Test
    fun `a snapshot without a revision always applies`() {
        // 0 = an older panel that sends none; -1 = nothing applied yet for this room.
        assertFalse(isOlderPartyRevision(0, 5))
        assertFalse(isOlderPartyRevision(1, -1))
        assertFalse(isOlderPartyRevision(0, -1))
    }

    @Test
    fun `the first push is always due`() {
        assertTrue(shouldPushPartyState(-1, false, -1L, 10_000L, 0, true))
    }

    @Test
    fun `a song or play state change pushes at once`() {
        // Play -> pause 200 ms after the last push: immediate, not after the interval.
        assertTrue(shouldPushPartyState(0, true, 10_000L, 10_200L, 0, false))
        // Next song while playing: immediate too.
        assertTrue(shouldPushPartyState(0, true, 10_000L, 10_200L, 1, true))
    }

    @Test
    fun `the same playing song re-pushes only once a second`() {
        assertFalse(shouldPushPartyState(0, true, 10_000L, 10_999L, 0, true))
        assertTrue(shouldPushPartyState(0, true, 10_000L, 11_000L, 0, true))
        assertTrue(shouldPushPartyState(0, true, 10_000L, 25_000L, 0, true))
    }

    @Test
    fun `an unchanged paused state never re-pushes`() {
        // The socket broadcasts this phone's own push back to it; re-pushing would loop.
        assertFalse(shouldPushPartyState(1, false, 10_000L, 10_200L, 1, false))
        assertFalse(shouldPushPartyState(1, false, 10_000L, 60_000L, 1, false))
    }

    @Test
    fun `a failed push is not remembered as sent`() {
        // The throttle only records landed pushes (PartySync), so with nothing landed the
        // next round is due again even inside the interval.
        assertTrue(shouldPushPartyState(-1, false, -1L, 10_100L, 0, true))
    }

    @Test
    fun `a paused seek pushes at once`() {
        // Paused at 10 s, then dragged to 40 s: the room must hear it even though nothing plays.
        assertTrue(shouldPushPartyState(1, false, 10_000L, 10_200L, 1, false, 40_000L, 10_000L))
        // A small seek counts too: the room seeks rather than drifting from the old spot.
        assertTrue(shouldPushPartyState(1, false, 10_000L, 10_200L, 1, false, 13_000L, 10_000L))
        assertTrue(shouldPushPartyState(1, false, 10_000L, 10_200L, 1, false, 10_500L, 10_000L))
        // A sub-quarter-second wobble is not a seek.
        assertFalse(shouldPushPartyState(1, false, 10_000L, 10_200L, 1, false, 10_100L, 10_000L))
    }

    @Test
    fun `a paused room's unchanged position does not re-push`() {
        // The socket echoes this phone's own push back to it; an unchanged state must not loop.
        assertFalse(shouldPushPartyState(1, false, 10_000L, 10_200L, 1, false, 10_000L, 10_000L))
        assertFalse(shouldPushPartyState(1, false, 10_000L, 60_000L, 1, false, 10_000L, 10_000L))
    }

    @Test
    fun `a playing position's natural advance is not a seek`() {
        // Half a second after the last push the song has advanced 500 ms: that is the regular
        // clock, not a seek, so the once-a-second report waits its turn.
        assertFalse(shouldPushPartyState(0, true, 10_000L, 10_500L, 0, true, 10_500L, 10_000L))
        // The same moment dragged forward ten seconds is a seek, pushed at once.
        assertTrue(shouldPushPartyState(0, true, 10_000L, 10_500L, 0, true, 20_000L, 10_000L))
    }

    @Test
    fun `a seek near the end does not walk the room into the next song`() {
        // 178 s into a 180 s song, three seconds of latency: still the same song.
        val long = listOf(song("long", 180_000), song("next", 120_000))
        val at = projectParty(long, 0, 178_000, true, 1_000_000, 1_000_000, 5_000, 8_000)
        assertEquals(0, at.index)
        assertEquals(180_000, at.positionMs)
        // Ten seconds past the end is a real advance, not latency.
        val after = projectParty(long, 0, 190_000, true, 1_000_000, 1_000_000, 5_000, 5_000)
        assertEquals(1, after.index)
        assertEquals(10_000, after.positionMs)
    }

    @Test
    fun `a one second old snapshot projects one second ahead`() {
        // Host pushed 1 s ago at 10 s into song a; the guest projection is 11 s in, well
        // inside the drift band, so no seek is needed between socket pushes.
        val at = projectParty(tracks, 0, 10_000, true, 1_000_000, 1_000_000, 5_000, 6_000)
        assertEquals(0, at.index)
        assertEquals(11_000, at.positionMs)
    }
}
