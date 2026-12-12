package com.spotineil.core.data

import com.metrolist.innertubex.TranscriptCue
import com.spotineil.core.data.lyrics.LrcParser
import com.spotineil.core.data.repository.LyricsQuery
import com.spotineil.core.data.repository.captionCuesToLines
import com.spotineil.core.data.repository.lyricLinesToLrc
import com.spotineil.core.data.repository.lyricSearchVariants
import com.spotineil.core.data.repository.pickLyricsCandidate
import com.spotineil.core.network.model.LrclibTrackDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsSourceTest {

    private fun candidate(
        title: String,
        artist: String,
        duration: Double?,
        synced: String? = null,
        plain: String? = null,
    ) = LrclibTrackDto(
        trackName = title,
        artistName = artist,
        duration = duration,
        syncedLyrics = synced,
        plainLyrics = plain,
    )

    @Test
    fun `caption cues become timed lines without noise or repeats`() {
        val cues = listOf(
            TranscriptCue("[Music]", 0, 2_000),
            TranscriptCue("first line", 2_000, 3_000),
            TranscriptCue("first line", 5_000, 1_000),
            TranscriptCue("second\nline here", 6_000, 2_000),
            TranscriptCue("♪", 8_000, 1_000),
        )

        val lines = captionCuesToLines(cues)

        assertEquals(listOf("first line", "second", "line here"), lines.map { it.text })
        assertEquals(listOf(2_000L, 6_000L, 6_000L), lines.map { it.timeMs })
    }

    @Test
    fun `caption lines survive an LRC round trip`() {
        val cues = listOf(
            TranscriptCue("hello world", 61_250, 2_000),
            TranscriptCue("second line", 65_000, 2_000),
        )

        val parsed = LrcParser.parse(lyricLinesToLrc(captionCuesToLines(cues)))

        assertEquals(listOf("hello world", "second line"), parsed.map { it.text })
        assertEquals(listOf(61_250L, 65_000L), parsed.map { it.timeMs })
    }

    @Test
    fun `search variants include the cleaned title and first artist once`() {
        val variants = lyricSearchVariants(
            LyricsQuery("Song (Official Video) feat. Guest", "Main Artist, Guest", null, 200_000),
        )

        assertTrue(("Song (Official Video) feat. Guest" to "Main Artist, Guest") in variants)
        assertTrue(("Song" to "Main Artist") in variants)
        assertEquals(variants.size, variants.toSet().size)
    }

    @Test
    fun `candidate scoring prefers synced exact title within a widened duration window`() {
        val query = LyricsQuery("Test Track", "The Test Band", null, 200_000)
        val candidates = listOf(
            candidate("Test Track", "The Test Band", 201.0, plain = "plain only"),
            candidate("Test Track", "The Test Band", 204.0, synced = "[00:01.00]synced"),
            candidate("Test Track Live", "The Test Band", 199.0, synced = "[00:01.00]live"),
            candidate("Test Track", "The Test Band", 260.0, synced = "[00:01.00]wrong length"),
        )

        val picked = pickLyricsCandidate(candidates, query)

        assertEquals("[00:01.00]synced", picked?.syncedLyrics)
    }

    @Test
    fun `candidate scoring ignores empty rows and far-off durations`() {
        val query = LyricsQuery("Test Track", "The Test Band", null, 200_000)
        val candidates = listOf(
            candidate("Test Track", "The Test Band", 200.0),
            candidate("Test Track", "The Test Band", 220.0, synced = "[00:01.00]far"),
        )

        assertEquals(null, pickLyricsCandidate(candidates, query))
    }
}
