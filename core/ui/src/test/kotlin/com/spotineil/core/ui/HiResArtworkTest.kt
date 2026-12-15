package com.spotineil.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** The Immersive artwork tries YouTube's big thumbnail first and falls back to what it had. */
class HiResArtworkTest {

    @Test
    fun `a youtube thumbnail grows to its biggest version first`() {
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/abc123/maxresdefault.jpg",
                "https://i.ytimg.com/vi/abc123/sddefault.jpg",
                "https://i.ytimg.com/vi/abc123/hqdefault.jpg",
            ),
            hiResCandidates("https://i.ytimg.com/vi/abc123/hqdefault.jpg", dataSaver = false),
        )
    }

    @Test
    fun `data saver stops at the middle size`() {
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/abc123/sddefault.jpg",
                "https://i.ytimg.com/vi/abc123/hqdefault.jpg",
            ),
            hiResCandidates("https://i.ytimg.com/vi/abc123/hqdefault.jpg", dataSaver = true),
        )
    }

    @Test
    fun `the given url is kept at the end and not duplicated`() {
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/abc123/maxresdefault.jpg",
                "https://i.ytimg.com/vi/abc123/sddefault.jpg",
                "https://i.ytimg.com/vi/abc123/hqdefault.jpg",
            ),
            hiResCandidates("https://i.ytimg.com/vi/abc123/maxresdefault.jpg", dataSaver = false),
        )
    }

    @Test
    fun `non-youtube artwork is left alone`() {
        val url = "https://example.com/cover.jpg"
        assertEquals(listOf(url), hiResCandidates(url, dataSaver = false))
        assertEquals(listOf(null), hiResCandidates(null, dataSaver = false))
    }
}
