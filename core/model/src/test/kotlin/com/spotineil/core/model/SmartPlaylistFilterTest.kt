package com.spotineil.core.model

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class SmartPlaylistFilterTest {

    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun at(year: Int): Long =
        LocalDate.of(year, 6, 15).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun song(id: String, artist: String = "Artist", durationSec: Int = 200) = PlayableMedia(
        mediaId = id,
        uri = "ytmusic:video:$id",
        title = "Song $id",
        artist = artist,
        durationMs = durationSec * 1000L,
    )

    private fun candidate(
        id: String,
        artist: String = "Artist",
        addedYear: Int = 2024,
        lastPlayedAtMs: Long? = null,
        durationSec: Int = 200,
    ) = SmartPlaylistCandidate(song(id, artist, durationSec), at(addedYear), lastPlayedAtMs)

    private val all = listOf(
        candidate("a", artist = "The Beatles", addedYear = 2024, lastPlayedAtMs = now - 2 * day, durationSec = 180),
        candidate("b", artist = "Queen", addedYear = 2022, lastPlayedAtMs = null, durationSec = 300),
        candidate("c", artist = "the beatles", addedYear = 2023, lastPlayedAtMs = now - 90 * day, durationSec = 240),
    )

    @Test
    fun emptyRulesMatchAllInOrder() {
        assertEquals(listOf("a", "b", "c"), filterSmartPlaylist(all, SmartPlaylistRules(), now).map { it.mediaId })
    }

    @Test
    fun artistContainsIgnoresCaseAndBlank() {
        assertEquals(listOf("a", "c"), filterSmartPlaylist(all, SmartPlaylistRules(artist = "BEATLES"), now).map { it.mediaId })
        assertEquals(3, filterSmartPlaylist(all, SmartPlaylistRules(artist = "   "), now).size)
        assertTrue(filterSmartPlaylist(all, SmartPlaylistRules(artist = "Nobody"), now).isEmpty())
    }

    @Test
    fun addedYearFilters() {
        assertEquals(listOf("b"), filterSmartPlaylist(all, SmartPlaylistRules(addedYear = 2022), now).map { it.mediaId })
        assertTrue(filterSmartPlaylist(all, SmartPlaylistRules(addedYear = 1999), now).isEmpty())
    }

    @Test
    fun playedWithinDaysExcludesNeverPlayedAndOld() {
        assertEquals(listOf("a"), filterSmartPlaylist(all, SmartPlaylistRules(playedWithinDays = 7), now).map { it.mediaId })
        assertEquals(listOf("a", "c"), filterSmartPlaylist(all, SmartPlaylistRules(playedWithinDays = 100), now).map { it.mediaId })
        // 0 means ignore the rule.
        assertEquals(3, filterSmartPlaylist(all, SmartPlaylistRules(playedWithinDays = 0), now).size)
    }

    @Test
    fun notPlayedWithinDaysIncludesNeverPlayed() {
        assertEquals(listOf("b", "c"), filterSmartPlaylist(all, SmartPlaylistRules(notPlayedWithinDays = 30), now).map { it.mediaId })
        assertEquals(listOf("b"), filterSmartPlaylist(all, SmartPlaylistRules(notPlayedWithinDays = 100), now).map { it.mediaId })
        assertEquals(listOf("b", "c"), filterSmartPlaylist(all, SmartPlaylistRules(notPlayedWithinDays = 7), now).map { it.mediaId })
        assertEquals(3, filterSmartPlaylist(all, SmartPlaylistRules(notPlayedWithinDays = 0), now).size)
    }

    @Test
    fun minAndMaxDurationAndUnknownLengthSkipped() {
        assertEquals(listOf("b"), filterSmartPlaylist(all, SmartPlaylistRules(minDurationSec = 250), now).map { it.mediaId })
        assertEquals(listOf("a", "c"), filterSmartPlaylist(all, SmartPlaylistRules(maxDurationSec = 240), now).map { it.mediaId })
        assertEquals(
            listOf("a", "c"),
            filterSmartPlaylist(all, SmartPlaylistRules(minDurationSec = 180, maxDurationSec = 240), now).map { it.mediaId },
        )
        val unknown = SmartPlaylistCandidate(PlayableMedia("u", "u", "U", "A", durationMs = 0), at(2024), null)
        assertEquals(
            listOf("u"),
            filterSmartPlaylist(listOf(unknown), SmartPlaylistRules(minDurationSec = 60, maxDurationSec = 600), now).map { it.mediaId },
        )
    }

    @Test
    fun rulesCombineWithAnd() {
        val rules = SmartPlaylistRules(artist = "beatles", addedYear = 2024, playedWithinDays = 30, maxDurationSec = 200)
        assertEquals(listOf("a"), filterSmartPlaylist(all, rules, now).map { it.mediaId })
        val none = SmartPlaylistRules(artist = "beatles", addedYear = 2022)
        assertTrue(filterSmartPlaylist(all, none, now).isEmpty())
    }

    @Test
    fun limitCutsTheList() {
        assertEquals(listOf("a", "b"), filterSmartPlaylist(all, SmartPlaylistRules(), now, limit = 2).map { it.mediaId })
        assertTrue(filterSmartPlaylist(all, SmartPlaylistRules(), now, limit = 0).isEmpty())
    }

    @Test
    fun fileRoundTripKeepsOldRowsWithoutNewFields() {
        val list = listOf(
            CustomSmartPlaylist("id1", "Chill", 123L, SmartPlaylistRules(artist = "Queen", minDurationSec = 100)),
            CustomSmartPlaylist("id2", "All", 456L),
        )
        assertEquals(list, CustomSmartPlaylistFile.decode(CustomSmartPlaylistFile.encode(list)))

        // An older file: no rules object, and an unknown extra field.
        val old = """[{"id":"old","name":"Old","createdAt":1},{"id":"x","name":"N","createdAt":2,"rules":{"artist":"A","future":true}}]"""
        val decoded = CustomSmartPlaylistFile.decode(old)
        assertEquals(2, decoded.size)
        assertEquals(SmartPlaylistRules(), decoded[0].rules)
        assertEquals("A", decoded[1].rules.artist)
        assertTrue(CustomSmartPlaylistFile.decode("not json").isEmpty())
    }
}
