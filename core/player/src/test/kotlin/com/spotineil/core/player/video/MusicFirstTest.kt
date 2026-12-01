package com.spotineil.core.player.video

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicFirstTest {

    @Test
    fun `the song needs the internet when it waits or is running low`() {
        assertTrue(MusicFirst.needsInternet(isLoading = true, isWaiting = true, readyMs = 0))
        assertTrue(MusicFirst.needsInternet(isLoading = true, isWaiting = false, readyMs = 3_000))
        assertFalse(MusicFirst.needsInternet(isLoading = true, isWaiting = false, readyMs = 30_000))
        // Nothing left to load (the end of the song, or a song saved on the phone).
        assertFalse(MusicFirst.needsInternet(isLoading = false, isWaiting = false, readyMs = 2_000))
    }

    @Test
    fun `a video waits for the music, but not forever`() = runTest {
        var low = true
        launch { delay(3_000); low = false }
        MusicFirst.await { low }
        assertEquals(3_000L, currentTime)

        MusicFirst.await { false }
        assertEquals(3_000L, currentTime)

        MusicFirst.await { true }
        assertEquals(18_000L, currentTime)
    }

    @Test
    fun `the next part isn't asked for until the music is fine, and nothing is lost`() = runTest {
        val asked = mutableListOf<Pair<Int, Long>>()
        val stream = flow {
            for (i in 1..3) {
                asked += i to currentTime
                emit(i)
            }
        }
        // Each time, the music needs a second.
        assertEquals(listOf(1, 2, 3), stream.musicFirst { delay(1_000) }.toList())
        assertEquals(listOf(1 to 1_000L, 2 to 2_000L, 3 to 3_000L), asked)
    }
}
