package com.spotineil.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotineil.core.designsystem.theme.SpotineilTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Car mode and karaoke cover the player: touching them must never press something behind them. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class FullScreenPagesTest {

    @get:Rule val compose = createComposeRule()

    private var behind = 0

    private fun show(page: @Composable () -> Unit) = compose.setContent {
        SpotineilTheme {
            Box(Modifier.fillMaxSize().testTag("screen")) {
                // Stands for the player's lyrics and buttons.
                Box(Modifier.fillMaxSize().background(Color.Red).clickable { behind++ })
                page()
            }
        }
    }

    private fun tapEverywhere() = compose.onNodeWithTag("screen", useUnmergedTree = true).performTouchInput {
        for (y in listOf(0.15f, 0.3f, 0.5f, 0.97f)) for (x in listOf(0.03f, 0.5f, 0.97f)) {
            click(Offset(width * x, height * y))
            advanceEventTime(400)
        }
    }

    @Test
    fun carModeKeepsTouchesButItsButtonsWork() {
        var toggled = 0
        show {
            CarModeScreen(
                title = "Title",
                artist = "Artist",
                imageUrl = null,
                isPlaying = true,
                isLiked = null,
                onPrevious = {},
                onTogglePlay = { toggled++ },
                onNext = {},
                onLike = {},
                onClose = {},
            )
        }
        tapEverywhere()
        compose.runOnIdle { assertEquals(0, behind) }

        val before = toggled
        // A real finger moves a little while pressing.
        compose.onNodeWithContentDescription("Pause").performTouchInput {
            down(center)
            moveBy(Offset(3f, 2f))
            moveBy(Offset(-2f, 1f))
            up()
        }
        compose.runOnIdle {
            assertEquals(before + 1, toggled)
            assertEquals(0, behind)
        }
    }

    @Test
    fun karaokeKeepsTouches() {
        show {
            KaraokeScreen(
                lyrics = null, positionMs = 0, durationMs = 100_000, title = "Title", artist = "Artist", imageUrl = null,
                isPlaying = true, onTogglePlay = {}, onClose = {},
            )
        }
        tapEverywhere()
        compose.runOnIdle { assertEquals(0, behind) }
    }

    @Test
    fun theTestItselfCanTouchWhatIsBehind() {
        show { Box(Modifier.fillMaxSize().background(Color.Black)) } // like car mode used to be
        tapEverywhere()
        compose.runOnIdle { assertTrue(behind > 0) }
    }
}
