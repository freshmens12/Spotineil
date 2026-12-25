package com.spotineil.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

class FollowedArtistTest {
    private fun msOf(date: LocalDate, hour: Int = 0): Long =
        date.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test fun followedArtistRoundTrip() {
        val list = listOf(
            FollowedArtist("SHEAN", "UC1", "https://img/1", followedAt = 1000L, lastCheckedAt = 2000L, knownReleaseIds = listOf("a", "b")),
            FollowedArtist("Cup of Joe"),
        )
        assertEquals(list, FollowedArtistFile.decode(FollowedArtistFile.encode(list)))
        assertEquals(emptyList<FollowedArtist>(), FollowedArtistFile.decode("not json"))
    }

    @Test fun newReleaseRoundTrip() {
        val list = listOf(NewRelease("SHEAN", "MPRE1", "Bagyo", "https://img/a", "2026-12-01", 5000L))
        assertEquals(list, NewReleaseFile.decode(NewReleaseFile.encode(list)))
        assertEquals(emptyList<NewRelease>(), NewReleaseFile.decode(""))
    }

    @Test fun firstCheckWithEmptyKnownIdsStillDetectsButRepositoryHandlesIt() {
        // detectNewReleases only compares ids; the repository skips the first check itself.
        val found = detectNewReleases(emptySet(), listOf(ReleaseCandidate("a", "New", null, "2026-01-02")), msOf(LocalDate.of(2026, 1, 1)))
        assertEquals(1, found.size)
    }

    @Test fun knownIdsAreSkipped() {
        val follow = msOf(LocalDate.of(2026, 1, 1))
        val found = detectNewReleases(setOf("a"), listOf(ReleaseCandidate("a", "A", null, "2026-01-02"), ReleaseCandidate("b", "B", null, "2026-01-02")), follow)
        assertEquals(listOf("b"), found.map { it.id })
    }

    @Test fun oldReleaseDateIsSkipped() {
        val follow = msOf(LocalDate.of(2026, 6, 15))
        val list = listOf(
            ReleaseCandidate("old", "Old", null, "2026-06-01"),
            ReleaseCandidate("edge", "Edge", null, "2026-06-14"),
            ReleaseCandidate("new", "New", null, "2026-06-15"),
        )
        val found = detectNewReleases(emptySet(), list, follow)
        assertEquals(listOf("edge", "new"), found.map { it.id })
    }

    @Test fun missingOrBadDateIsKept() {
        val follow = msOf(LocalDate.of(2026, 6, 15))
        val list = listOf(ReleaseCandidate("none", "No date", null, null), ReleaseCandidate("bad", "Bad", null, "soon"))
        assertEquals(2, detectNewReleases(emptySet(), list, follow).size)
    }

    @Test fun nextCheckBeforeAndAfterNine() {
        val zone = ZoneId.systemDefault()
        val before = LocalDate.of(2026, 12, 24).atTime(8, 30).atZone(zone).toInstant().toEpochMilli()
        val expectedSameDay = LocalDate.of(2026, 12, 24).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedSameDay, nextReleaseCheckAtMs(before))

        val after = LocalDate.of(2026, 12, 24).atTime(9, 30).atZone(zone).toInstant().toEpochMilli()
        val expectedNextDay = LocalDate.of(2026, 12, 25).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(expectedNextDay, nextReleaseCheckAtMs(after))
        assertTrue(nextReleaseCheckAtMs(after) > after)
        assertTrue(Instant.ofEpochMilli(nextReleaseCheckAtMs(before)).atZone(zone).toLocalTime().hour == 9)
        assertFalse(nextReleaseCheckAtMs(before) <= before)
    }
}
