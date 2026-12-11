package com.spotineil.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLinkTest {

    @Test
    fun `watch link gives the video id`() {
        val link = YouTubeLinks.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s")
        assertEquals("dQw4w9WgXcQ", link?.videoId)
        assertEquals(null, link?.playlistId)
    }

    @Test
    fun `music watch link with a playlist keeps both, playlist gets the VL prefix`() {
        val link = YouTubeLinks.parse("https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=PL1234567890")
        assertEquals("dQw4w9WgXcQ", link?.videoId)
        assertEquals("PL1234567890", link?.playlistId)
        assertEquals("VLPL1234567890", link?.browseId)
    }

    @Test
    fun `album list ids are already browse ids`() {
        val link = YouTubeLinks.parse("https://music.youtube.com/playlist?list=MPREb1234567890")
        assertEquals("MPREb1234567890", link?.browseId)
        assertEquals(null, link?.videoId)
    }

    @Test
    fun `short links and shorts give the video id`() {
        assertEquals("dQw4w9WgXcQ", YouTubeLinks.parse("https://youtu.be/dQw4w9WgXcQ?si=abc")?.videoId)
        assertEquals("dQw4w9WgXcQ", YouTubeLinks.parse("https://www.youtube.com/shorts/dQw4w9WgXcQ")?.videoId)
        assertEquals("dQw4w9WgXcQ", YouTubeLinks.parse("https://m.youtube.com/live/dQw4w9WgXcQ")?.videoId)
    }

    @Test
    fun `channel link gives the channel id`() {
        val link = YouTubeLinks.parse("https://www.youtube.com/channel/UCuAXFkgDxqzXRfAhg5YyZqQ")
        assertEquals("UCuAXFkgDxqzXRfAhg5YyZqQ", link?.channelId)
    }

    @Test
    fun `a shared message with words around the link still parses`() {
        val link = YouTubeLinks.parse("listen to this https://youtu.be/dQw4w9WgXcQ, it's good")
        assertEquals("dQw4w9WgXcQ", link?.videoId)
    }

    @Test
    fun `other hosts and junk are not YouTube links`() {
        assertNull(YouTubeLinks.parse("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(YouTubeLinks.parse("https://www.youtube.com/"))
        assertNull(YouTubeLinks.parse("https://www.youtube.com/@somechannel"))
        assertNull(YouTubeLinks.parse("not a link at all"))
        assertNull(YouTubeLinks.parse(null))
        assertNull(YouTubeLinks.parse("spotineil://panel?code=abc"))
    }
}
