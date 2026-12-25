package com.spotineil.core.model

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class LyricsSearchTest {

    @Test
    fun normalizeTrimsLowercasesAndCollapsesSpaces() {
        assertEquals("hello world", normalizeLyricsSearch("  Hello   WORLD  "))
        assertEquals("", normalizeLyricsSearch("a"))
        assertEquals("", normalizeLyricsSearch("  "))
        assertEquals("ab", normalizeLyricsSearch("AB"))
    }

    @Test
    fun snippetPicksMatchingLine() {
        val text = "song title\nfirst line\nWe will rock YOU tonight\nlast line"
        assertEquals("We will rock YOU tonight", lyricsSnippet(text, "ROCK"))
        assertNull(lyricsSnippet(text, "nothing here"))
        assertNull(lyricsSnippet(text, "x"))
    }

    @Test
    fun snippetCutsAroundTheMatch() {
        val long = "a".repeat(100) + " needle " + "b".repeat(100)
        val snippet = lyricsSnippet(long, "needle", maxChars = 30)
        assertTrue(snippet != null && snippet.contains("needle"))
        assertTrue(snippet!!.startsWith("…") && snippet.endsWith("…"))
        assertTrue(snippet.length <= 32)
    }
}
