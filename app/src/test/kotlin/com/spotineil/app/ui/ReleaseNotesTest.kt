package com.spotineil.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The release notes must read well, whatever the changelog looks like. */
class ReleaseNotesTest {
    @Test
    fun `sections and named points`() {
        val notes = parseNotes(
            """
            ### Added
            - **Music videos**: switch between **Song** and **Video**.
            - **Full screen** turns the phone sideways.

            ### Fixed
            - Search could close the app.
            """.trimIndent(),
        )
        assertEquals(listOf("Added", "Fixed"), notes.map { it.title })
        assertEquals(NotePoint("Music videos", "switch between **Song** and **Video**."), notes[0].points[0])
        assertEquals(NotePoint("Full screen", "turns the phone sideways."), notes[0].points[1])
        assertEquals(NotePoint("", "Search could close the app."), notes[1].points[0])
    }

    @Test
    fun `a point on several lines stays one point, text without a heading still shows`() {
        val notes = parseNotes("Some words first.\n### Changed\n- **Faster**: songs show\n  as soon as they are found.\n### Empty\n")
        assertEquals(2, notes.size)
        assertEquals(NotePoint("", "Some words first."), notes[0].points.single())
        assertEquals("songs show as soon as they are found.", notes[1].points.single().text)
    }

    @Test
    fun `no Markdown marks are left in the text`() {
        val text = noteText("Tap **Video** or `Song`.")
        assertEquals("Tap Video or Song.", text.text)
        assertTrue(text.spanStyles.size == 1)
    }

    @Test
    fun `the real 1_21_0 notes all become points`() {
        val changelog = java.io.File("../CHANGELOG.md").takeIf { it.exists() } ?: return
        val notes = changelog.readText().substringAfter("## [1.21.0]").substringAfter("\n").substringBefore("\n## [")
        val sections = parseNotes(notes)
        assertEquals(listOf("Added", "Changed", "Fixed"), sections.map { it.title })
        assertTrue(sections.all { s -> s.points.all { it.title.isNotEmpty() && !it.text.contains("**:") } })
    }
}
