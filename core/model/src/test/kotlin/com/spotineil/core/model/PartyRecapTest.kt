package com.spotineil.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PartyRecapTest {
    private val media = PlayableMedia(
        mediaId = "youtube:abc",
        uri = "ytmusic:video:abc",
        title = "Bagyo",
        artist = "SHEAN",
    )

    private fun played(addedBy: String?) = PartyRecapPlayed(media, addedBy, "2026-12-24T11:00:00.000Z")

    @Test fun topAddersCountsAndSorts() {
        val list = listOf(
            played("Ben"), played("Ana"), played("Ben"), played("Cy"), played("Ana"), played("Ben"),
        )
        assertEquals(listOf("Ben" to 3, "Ana" to 2, "Cy" to 1), recapTopAdders(list))
    }

    @Test fun topAddersSkipsNullAndBlankAndRespectsLimit() {
        val list = listOf(played(null), played("  "), played("Ben"), played("Ana"))
        assertEquals(listOf("Ana" to 1, "Ben" to 1), recapTopAdders(list))
        assertEquals(listOf("Ana" to 1), recapTopAdders(list, limit = 1))
        assertEquals(emptyList<Pair<String, Int>>(), recapTopAdders(list, limit = 0))
    }

    @Test fun topAddersTiesSortByName() {
        val list = listOf(played("Zed"), played("Ana"), played("Mia"))
        assertEquals(listOf("Ana" to 1, "Mia" to 1, "Zed" to 1), recapTopAdders(list))
    }

    @Test fun decodeWithMissingOptionalFields() {
        val json = """
            {
              "code": "ABC234",
              "name": "Friday party",
              "ended_at": "2026-12-24T12:00:00.000Z",
              "host": "Ana",
              "members": ["Ana", "Ben"],
              "played": [
                { "track": "{\"mediaId\":\"youtube:abc\",\"uri\":\"ytmusic:video:abc\",\"title\":\"Bagyo\",\"artist\":\"SHEAN\"}" },
                { "track": "{\"mediaId\":\"youtube:def\",\"uri\":\"ytmusic:video:def\",\"title\":\"Risk It All\",\"artist\":\"Bruno Mars\"}", "added_by": "Ben", "played_at": "2026-12-24T11:40:00.000Z" }
              ]
            }
        """.trimIndent()
        val recap = decodePartyRecap(json)!!
        assertEquals("ABC234", recap.code)
        assertEquals("Friday party", recap.name)
        assertEquals("Ana", recap.host)
        assertEquals(listOf("Ana", "Ben"), recap.members)
        assertEquals(2, recap.played.size)
        assertEquals("Bagyo", recap.played[0].media.title)
        assertNull(recap.played[0].addedBy)
        assertEquals("", recap.played[0].playedAt)
        assertEquals("Ben", recap.played[1].addedBy)
        assertEquals("2026-12-24T11:40:00.000Z", recap.played[1].playedAt)
    }

    @Test fun decodeSkipsUnsafeAndBadTracks() {
        val json = """
            {
              "code": "ABC234",
              "played": [
                { "track": "{\"mediaId\":\"local:1\",\"uri\":\"file:///sdcard/a.mp3\",\"title\":\"Local\",\"artist\":\"X\"}" },
                { "track": "not json" },
                { "track": "{\"mediaId\":\"audius:1\",\"uri\":\"https://example.com/a.mp3\",\"title\":\"Stream\",\"artist\":\"Y\"}" }
              ]
            }
        """.trimIndent()
        val recap = decodePartyRecap(json)!!
        assertEquals(listOf("Stream"), recap.played.map { it.media.title })
        assertTrue(recap.played.all { it.media.uri.startsWith("https://") || it.media.uri.startsWith("ytmusic:") })
    }

    @Test fun decodeEmptyOrBrokenGivesDefaultsOrNull() {
        val empty = decodePartyRecap("{}")!!
        assertEquals("", empty.code)
        assertEquals(emptyList<PartyRecapPlayed>(), empty.played)
        assertNull(decodePartyRecap("not a recap"))
    }
}
