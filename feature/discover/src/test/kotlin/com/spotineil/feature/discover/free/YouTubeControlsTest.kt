package com.spotineil.feature.discover.free

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spotineil.core.designsystem.theme.SpotineilTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class YouTubeControlsTest {

    @get:Rule val compose = createComposeRule()

    private fun controls(
        loading: Boolean = false,
        playing: Boolean = true,
        buffering: Boolean = false,
        hasPrevious: Boolean = true,
        hasNext: Boolean = true,
        canRestart: Boolean = true,
        calls: MutableList<String> = mutableListOf(),
    ) {
        compose.setContent {
            SpotineilTheme {
                YouTubePlaybackControls(
                    loading = loading,
                    playing = playing,
                    buffering = buffering,
                    hasPrevious = hasPrevious,
                    hasNext = hasNext,
                    canRestart = canRestart,
                    onPrevious = { calls += "previous" },
                    onTogglePlayPause = { calls += "toggle" },
                    onNext = { calls += "next" },
                )
            }
        }
    }

    @Test
    fun playPauseAndSkippingInvokeTheirActions() {
        val calls = mutableListOf<String>()
        controls(playing = false, calls = calls)
        compose.onNodeWithContentDescription("Play").assertIsDisplayed()
        compose.onNodeWithTag("yt_play_pause").performClick()
        compose.onNodeWithContentDescription("Next").performClick()
        compose.onNodeWithContentDescription("Previous").performClick()
        assertEquals(listOf("toggle", "next", "previous"), calls)
    }

    /** While the video loads the middle button shows a spinner: no Play or Pause icon. */
    @Test
    fun loadingShowsASpinnerInsteadOfAnIcon() {
        compose.mainClock.autoAdvance = false
        controls(loading = true)
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithTag("yt_play_pause").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play").assertDoesNotExist()
        compose.onNodeWithContentDescription("Pause").assertDoesNotExist()
    }

    @Test
    fun bufferingShowsPause() {
        controls(playing = false, buffering = true)
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
    }

    @Test
    fun skippingIsOffWithoutANextOrPreviousSong() {
        val calls = mutableListOf<String>()
        controls(playing = true, hasPrevious = false, hasNext = false, canRestart = false, calls = calls)
        compose.onNodeWithContentDescription("Next").performClick()
        compose.onNodeWithContentDescription("Previous").performClick()
        assertEquals(emptyList<String>(), calls)
    }
}
