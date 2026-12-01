package com.spotineil.feature.discover.free

import com.spotineil.core.model.ArchiveCollection
import com.spotineil.core.model.Podcast
import com.spotineil.core.model.RadioStation
import com.spotineil.core.model.StreamTrack
import com.spotineil.core.model.YouTubeVideo
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A slow source must never keep the songs that were already found from showing. */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchProgressTest {

    private val video = mockk<YouTubeVideo>()
    private val free = mockk<StreamTrack>()
    private val remix = mockk<StreamTrack>()
    private val album = mockk<ArchiveCollection>()
    private val station = mockk<RadioStation>()
    private val podcast = mockk<Podcast>()

    private class Shown(val at: Long, val results: FreeSearchResults)

    private fun <T> after(ms: Long, value: T?): suspend () -> List<T> = {
        delay(ms)
        if (value == null) throw IOException("no connection") else listOf(value)
    }

    /** The times measured on a laptop; null means that source fails. */
    private fun sources(
        youTube: Pair<Long, YouTubeVideo?> = 900L to video,
        songs: Pair<Long, StreamTrack?> = 1_100L to free,
        remixes: Pair<Long, StreamTrack?> = 22_000L to remix,
        albums: Pair<Long, ArchiveCollection?> = 4_300L to album,
        stations: Pair<Long, RadioStation?> = 1_500L to station,
        podcasts: Pair<Long, Podcast?> = 500L to podcast,
    ) = SearchSources(
        after(youTube.first, youTube.second), after(songs.first, songs.second), after(remixes.first, remixes.second),
        after(albums.first, albums.second), after(stations.first, stations.second), after(podcasts.first, podcasts.second),
    )

    private suspend fun TestScope.run(sources: SearchSources, othersAfterMs: Long = 0L): List<Shown> =
        searchProgress(sources, othersAfterMs).transform { emit(Shown(currentTime, it)) }.toList()

    @Test
    fun `songs show as soon as the main catalog answers`() = runTest {
        val shown = run(sources())
        assertEquals(900L, shown.first().at)
        assertEquals(listOf(video), shown.first().results.youTube)
        // Faster sources wait for it, so it never pushes them down.
        assertEquals(listOf(podcast), shown.first().results.podcasts)
        assertTrue(SearchFilter.Songs in shown.first().results.waiting)
    }

    @Test
    fun `the rest is added as it arrives, and a very slow source is given up`() = runTest {
        val shown = run(sources())
        assertEquals(listOf(900L, 1_100L, 1_500L, 4_300L, OTHERS_TIMEOUT_MS), shown.map { it.at })
        val last = shown.last().results
        assertEquals(listOf(video), last.youTube)
        assertEquals(listOf(free), last.songs)
        assertEquals(listOf(album), last.collections)
        assertEquals(listOf(station), last.stations)
        assertTrue(last.waiting.isEmpty())
        // What was found never disappears again.
        shown.zipWithNext { a, b ->
            assertTrue(b.results.youTube.containsAll(a.results.youTube))
            assertTrue(b.results.songs.containsAll(a.results.songs))
            assertTrue(a.results.waiting.containsAll(b.results.waiting))
        }
    }

    @Test
    fun `when the main catalog is slow, the rest shows without it`() = runTest {
        val shown = run(sources(youTube = 8_000L to video))
        assertEquals(MAIN_FIRST_MS, shown.first().at)
        assertTrue(shown.first().results.youTube.isEmpty())
        assertEquals(listOf(free), shown.first().results.songs)
        assertEquals(listOf(video), shown.first { it.at == 8_000L }.results.youTube)
    }

    @Test
    fun `when the main catalog fails, that is said and the rest still shows`() = runTest {
        val shown = run(sources(youTube = 300L to null))
        assertEquals(300L, shown.first().at)
        assertNotNull(shown.first().results.youTubeError)
        // Nothing found yet isn't the same as nothing to find.
        assertTrue(shown.first().results.isEmpty)
        assertTrue(shown.first().results.waiting.isNotEmpty())
        assertEquals(listOf(free), shown.last().results.songs)
    }

    @Test
    fun `free songs keep their order whichever comes first`() = runTest {
        val shown = run(sources(songs = 3_000L to free, remixes = 1_000L to remix))
        assertEquals(listOf(remix), shown.first { it.at == 1_000L }.results.songs)
        assertEquals(listOf(free, remix), shown.last().results.songs)
    }

    @Test
    fun `while typing the others start a little later`() = runTest {
        val shown = run(sources(), othersAfterMs = 350L)
        assertEquals(900L, shown.first().at)
        assertEquals(listOf(podcast), shown.first().results.podcasts) // 350 + 500
        assertEquals(1_450L, shown[1].at)
    }

    @Test
    fun `it only fails when every source did`() = runTest {
        val down = sources(
            youTube = 400L to null, songs = 100L to null, remixes = 200L to null,
            albums = 300L to null, stations = 500L to null, podcasts = 600L to null,
        )
        assertTrue(runCatching { run(down) }.exceptionOrNull() is IOException)
        val one = sources(
            youTube = 400L to null, songs = 100L to null, remixes = 200L to null,
            albums = 300L to null, stations = 500L to null, podcasts = 600L to podcast,
        )
        val shown = run(one)
        assertEquals(listOf(podcast), shown.last().results.podcasts)
        assertTrue(shown.last().results.waiting.isEmpty())
        assertFalse(shown.last().results.isEmpty)
    }
}
