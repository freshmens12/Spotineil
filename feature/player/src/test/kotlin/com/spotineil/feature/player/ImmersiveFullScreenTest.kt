package com.spotineil.feature.player

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotineil.core.designsystem.theme.SpotineilTheme
import com.spotineil.core.model.LyricLine
import com.spotineil.core.model.Lyrics
import com.spotineil.core.model.LyricsAppearance
import com.spotineil.core.ui.ImmersiveFullScreenLyrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The Immersive landscape screen: the transport pill's back/forward 10 seconds and the
 * hide-lyrics button (which leaves only the background on screen), and that a locked party
 * refuses the seeks. Paused throughout, so the controls stay on screen instead of timing out.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ImmersiveFullScreenTest {

    @get:Rule val compose = createComposeRule()

    private fun show(locked: Boolean, seeks: MutableList<Long>) {
        val lyrics = Lyrics(
            lines = listOf(
                LyricLine(0L, "First line"),
                LyricLine(10_000L, "Second line"),
                LyricLine(20_000L, "Third line"),
            ),
            isSynced = true,
        )
        compose.setContent {
            SpotineilTheme {
                ImmersiveFullScreenLyrics(
                    imageUrl = null,
                    title = "City Girl",
                    artist = "Shanti Dope",
                    lyrics = lyrics,
                    positionMs = 5_000L,
                    offsetMs = 0L,
                    appearance = LyricsAppearance(),
                    isPlaying = false,
                    transportLocked = locked,
                    onSeek = {},
                    onSeekBy = { seeks += it },
                    onTogglePlayPause = {},
                    onNext = {},
                    onPrevious = {},
                    onClose = {},
                )
            }
        }
    }

    @Test
    fun hideLyricsHidesTheSquareAndTheWordsAndShowsThemAgain() {
        show(locked = false, seeks = mutableListOf())
        compose.onNodeWithTag("immersive_lyrics_list").assertExists()
        compose.onNodeWithTag("immersive_title").assertExists()

        compose.onNodeWithTag("immersive_hide_lyrics").performClick()
        compose.onNodeWithTag("immersive_lyrics_list").assertDoesNotExist()
        compose.onNodeWithTag("immersive_title").assertDoesNotExist()

        compose.onNodeWithTag("immersive_hide_lyrics").performClick()
        compose.onNodeWithTag("immersive_lyrics_list").assertExists()
        compose.onNodeWithTag("immersive_title").assertExists()
    }

    @Test
    fun backAndForwardTenSecondsSeekByTenSeconds() {
        val seeks = mutableListOf<Long>()
        show(locked = false, seeks = seeks)

        compose.onNodeWithTag("immersive_back_10").performClick()
        compose.onNodeWithTag("immersive_forward_10").performClick()

        compose.runOnIdle { assertEquals(listOf(-10_000L, 10_000L), seeks.toList()) }
    }

    @Test
    fun lockedPartyRefusesTheTenSecondSeeks() {
        val seeks = mutableListOf<Long>()
        show(locked = true, seeks = seeks)

        // The buttons are disabled while locked: clicking one does nothing.
        runCatching { compose.onNodeWithTag("immersive_back_10").performClick() }
        runCatching { compose.onNodeWithTag("immersive_forward_10").performClick() }

        compose.runOnIdle { assertTrue(seeks.isEmpty()) }
    }
}
