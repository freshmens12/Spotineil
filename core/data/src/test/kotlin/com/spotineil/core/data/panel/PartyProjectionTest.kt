package com.spotineil.core.data.panel

import com.spotineil.core.model.PlayableMedia
import org.junit.Assert.assertEquals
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
}
