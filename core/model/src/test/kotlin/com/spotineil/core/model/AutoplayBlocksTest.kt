package com.spotineil.core.model

import org.junit.Test
import org.junit.Assert.assertEquals

class AutoplayBlocksTest {
    private data class Song(val artist: String, val id: String)

    private fun filter(songs: List<Song>, blocks: List<AutoplayBlock>) =
        songs.filterBlocked(blocks, { it.artist }, { it.id })

    @Test fun roundTrip() {
        val list = listOf(
            AutoplayBlock(artist = "Cup of Joe", addedAt = 1L),
            AutoplayBlock(artist = "SHEAN", mediaId = "youtube:abc", title = "Bagyo", addedAt = 2L),
        )
        assertEquals(list, AutoplayBlockFile.decode(AutoplayBlockFile.encode(list)))
        assertEquals(emptyList<AutoplayBlock>(), AutoplayBlockFile.decode("broken"))
    }

    @Test fun artistBlockRemovesTheirSongs() {
        val songs = listOf(Song("Cup of Joe", "1"), Song("SHEAN", "2"))
        val left = filter(songs, listOf(AutoplayBlock(artist = "Cup of Joe")))
        assertEquals(listOf("2"), left.map { it.id })
    }

    @Test fun songBlockRemovesOnlyThatId() {
        val songs = listOf(Song("Cup of Joe", "youtube:1"), Song("Cup of Joe", "youtube:2"))
        val blocks = listOf(AutoplayBlock(artist = "Cup of Joe", mediaId = "youtube:1", title = "One"))
        assertEquals(listOf("youtube:2"), filter(songs, blocks).map { it.id })
    }

    @Test fun caseAndExtraSpacesMatch() {
        val songs = listOf(Song("  cup of JOE ", "1"))
        assertEquals(listOf<Song>(), filter(songs, listOf(AutoplayBlock(artist = "Cup Of Joe"))))
        assertEquals("cup of joe", blockedArtistKey("  Cup Of Joe  "))
    }

    @Test fun multiArtistNameMatchesFirstArtist() {
        val songs = listOf(Song("Cup of Joe, Janine", "1"), Song("Janine", "2"))
        assertEquals(listOf("2"), filter(songs, listOf(AutoplayBlock(artist = "Cup of Joe"))).map { it.id })
    }

    @Test fun emptyBlocksKeepEverything() {
        val songs = listOf(Song("A", "1"), Song("B", "2"))
        assertEquals(songs, filter(songs, emptyList()))
    }
}
