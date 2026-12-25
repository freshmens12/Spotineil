package com.spotineil.core.player

import com.spotineil.core.model.NowPlayingTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerPlanTest {

    @Test
    fun `album key trims and lowercases the album`() {
        assertEquals("the album", albumKey("  The Album ", "ytmusic:a"))
        assertEquals("the album", albumKey("THE ALBUM", "ytmusic:b"))
    }

    @Test
    fun `blank album makes the song its own album`() {
        assertEquals("song:ytmusic:a", albumKey("", "ytmusic:a"))
        assertEquals("song:ytmusic:a", albumKey("   ", "ytmusic:a"))
        val track = NowPlayingTrack("ytmusic:a", "T", "A", null, " ", null, 1000L, null)
        assertEquals("song:ytmusic:a", albumKey(track))
    }

    @Test
    fun `last of album with same, different and empty next`() {
        assertFalse(isLastOfAlbum("album x", "Album X"))
        assertTrue(isLastOfAlbum("album x", "Album Y"))
        assertTrue(isLastOfAlbum("album x", null))
        assertTrue(isLastOfAlbum("album x", ""))
    }

    @Test
    fun `last counted song for null, one and two`() {
        assertFalse(isLastCountedSong(null))
        assertFalse(isLastCountedSong(2))
        assertTrue(isLastCountedSong(1))
        assertTrue(isLastCountedSong(0))
    }
}
