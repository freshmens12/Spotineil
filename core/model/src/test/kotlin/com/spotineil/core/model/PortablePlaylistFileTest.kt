package com.spotineil.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PortablePlaylistFileTest {

    private val song = PlayableMedia(
        mediaId = "${YOUTUBE_MEDIA_PREFIX}dQw4w9WgXcQ",
        uri = "ytmusic:video:dQw4w9WgXcQ",
        title = "Song One",
        artist = "Artist",
        album = "Album",
        artworkUrl = "https://example.com/a.jpg",
        durationMs = 213_000,
    )
    private val stream = PlayableMedia(
        mediaId = "audius:42",
        uri = "https://example.com/stream.mp3",
        title = "Song Two",
        artist = "Someone",
        durationMs = 120_000,
    )

    @Test
    fun `json comes back exactly`() {
        val text = PortablePlaylistFile.encodeJson("Road trip", listOf(song, stream))
        val back = PortablePlaylistFile.decodeJson(text)!!
        assertEquals("Road trip", back.name)
        assertEquals(listOf(song, stream), back.songs)
    }

    @Test
    fun `spotineil m3u comes back exactly`() {
        val text = PortablePlaylistFile.encodeM3u("Road trip", listOf(song, stream))
        val back = PortablePlaylistFile.decodeM3u(text, "fallback")!!
        assertEquals("Road trip", back.name)
        assertEquals(listOf(song.mediaId, stream.mediaId), back.songs.map { it.mediaId })
        assertEquals(listOf(song.uri, stream.uri), back.songs.map { it.uri })
        assertEquals("Song One", back.songs[0].title)
        assertEquals("Artist", back.songs[0].artist)
        assertEquals(213_000L, back.songs[0].durationMs)
    }

    @Test
    fun `a plain m3u from another app keeps its youtube links and stream links`() {
        val text = """
            #EXTM3U
            #EXTINF:200,Band - Tune
            https://www.youtube.com/watch?v=dQw4w9WgXcQ
            #EXTINF:90,Radio jingle
            https://example.com/jingle.mp3
        """.trimIndent()
        val back = PortablePlaylistFile.decodeM3u(text, "Imported")!!
        assertEquals(2, back.songs.size)
        assertEquals("${YOUTUBE_MEDIA_PREFIX}dQw4w9WgXcQ", back.songs[0].mediaId)
        assertEquals("https://example.com/jingle.mp3", back.songs[1].uri)
        assertEquals("Radio jingle", back.songs[1].title)
    }

    @Test
    fun `a text file that is not a playlist gives nothing`() {
        val lyrics = "Never gonna give you up\nNever gonna let you down\n"
        assertNull(PortablePlaylistFile.decodeM3u(lyrics, "Imported"))
    }

    @Test
    fun `lines that are not links are skipped, the links are kept`() {
        val text = "some note\nhttps://example.com/a.mp3\nanother note\n/sdcard/Music/b.mp3\n"
        val back = PortablePlaylistFile.decodeM3u(text, "Imported")!!
        assertEquals(listOf("https://example.com/a.mp3", "/sdcard/Music/b.mp3"), back.songs.map { it.uri })
    }

    @Test
    fun `broken json gives nothing`() {
        assertNull(PortablePlaylistFile.decodeJson("{ not json"))
        assertNull(PortablePlaylistFile.decodeJson("""{"name":"Empty","songs":[]}"""))
    }

    @Test
    fun `a pipe or a new line in a title cannot break the file`() {
        val tricky = stream.copy(mediaId = "audius:7", title = "A | B\nC", album = "X|Y")
        val back = PortablePlaylistFile.decodeM3u(PortablePlaylistFile.encodeM3u("P", listOf(tricky)), "P")!!
        assertEquals(1, back.songs.size)
        assertEquals("audius:7", back.songs[0].mediaId)
        assertEquals(stream.uri, back.songs[0].uri)
    }

    @Test
    fun `text list title and artist are split on the first dash`() {
        val entries = parseTextList("Bagyo - SHEAN\nOnly a title\n")
        assertEquals(listOf(TextListEntry("Bagyo", "SHEAN"), TextListEntry("Only a title", "")), entries)
    }

    @Test
    fun `text list skips blank and hash lines and removes a BOM`() {
        val entries = parseTextList("\uFEFFSong - Artist\n\n# comment\n   \nOther - Someone\n")
        assertEquals(listOf(TextListEntry("Song", "Artist"), TextListEntry("Other", "Someone")), entries)
    }

    @Test
    fun `text list accepts an en dash`() {
        assertEquals(listOf(TextListEntry("Song", "Artist")), parseTextList("Song \u2013 Artist"))
    }

    @Test
    fun `text list keeps the first split for a title with a dash`() {
        assertEquals(listOf(TextListEntry("Song", "Name - Remix")), parseTextList("Song - Name - Remix"))
    }

    @Test
    fun `text list removes duplicates and empty titles`() {
        val entries = parseTextList("Song - Artist\nsong - artist\nSong - Artist\nOther - Artist")
        assertEquals(listOf(TextListEntry("Song", "Artist"), TextListEntry("Other", "Artist")), entries)
    }

    @Test
    fun `empty text gives an empty text list`() {
        assertEquals(emptyList<TextListEntry>(), parseTextList(""))
        assertEquals(emptyList<TextListEntry>(), parseTextList("\n\n# only comments\n"))
    }

    @Test
    fun `text list is capped at two hundred lines`() {
        val text = (1..250).joinToString("\n") { "Song $it - Artist $it" }
        val entries = parseTextList(text)
        assertEquals(200, entries.size)
        assertEquals(MAX_TEXT_LIST_LINES, entries.size)
        assertEquals("Song 1", entries.first().title)
        assertEquals("Song 200", entries.last().title)
    }
}
