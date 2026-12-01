package com.spotineil.feature.discover.free

import com.spotineil.core.model.ArchiveCollection
import com.spotineil.core.model.Podcast
import com.spotineil.core.model.RadioStation
import com.spotineil.core.model.StreamTrack
import com.spotineil.core.model.YouTubeVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/** Where a search looks. Each can be slow or fail without holding up the others. */
internal class SearchSources(
    /** The main catalog: what people almost always search for. */
    val youTube: suspend () -> List<YouTubeVideo>,
    val songs: suspend () -> List<StreamTrack>,
    val moreSongs: suspend () -> List<StreamTrack>,
    val collections: suspend () -> List<ArchiveCollection>,
    val stations: suspend () -> List<RadioStation>,
    val podcasts: suspend () -> List<Podcast>,
)

/**
 * Searches everywhere at once and gives what was found so far, again and again as more arrives. The
 * main catalog comes first, so nothing above it moves later: the rest only shows before it when it
 * takes long. The others start [othersAfterMs] later. Fails only when every source did.
 */
internal fun searchProgress(sources: SearchSources, othersAfterMs: Long = 0L): Flow<FreeSearchResults> = channelFlow {
    val lock = Mutex()
    var found = FreeSearchResults(waiting = SearchFilter.entries.toSet() - SearchFilter.All)
    var free = emptyList<StreamTrack>()
    var remixes = emptyList<StreamTrack>()
    val left = SearchFilter.entries.associateWith { if (it == SearchFilter.Songs) 3 else 1 }.toMutableMap()
    var mainDone = false
    var waitedLong = false
    var succeeded = 0
    var firstError: Throwable? = null
    var finished = 0

    suspend fun show() {
        if (mainDone || (waitedLong && !found.isEmpty) || found.waiting.isEmpty()) send(found)
    }

    fun <T> source(part: SearchFilter, main: Boolean = false, get: suspend () -> T, add: FreeSearchResults.(T) -> FreeSearchResults) = launch {
        if (!main) delay(othersAfterMs)
        val result = try {
            Result.success(if (main) get() else withTimeout(OTHERS_TIMEOUT_MS) { get() })
        } catch (e: TimeoutCancellationException) {
            Result.failure(e) // too slow, not cancelled
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        lock.withLock {
            finished++
            result.onSuccess { succeeded++ }.onFailure { if (main || firstError == null) firstError = it }
            left[part] = left.getValue(part) - 1
            found = result.fold({ found.add(it) }, { if (main) found.copy(youTubeError = it) else found })
                .let { if (left[part] == 0) it.copy(waiting = it.waiting - part) else it }
            if (main) mainDone = true
            if (finished == SOURCES && succeeded == 0) throw firstError!!
            show()
        }
    }

    source(SearchFilter.Songs, main = true, sources.youTube) { copy(youTube = it) }
    source(SearchFilter.Songs, get = sources.songs) { free = it; copy(songs = free + remixes) }
    source(SearchFilter.Songs, get = sources.moreSongs) { remixes = it; copy(songs = free + remixes) }
    source(SearchFilter.Albums, get = sources.collections) { copy(collections = it) }
    source(SearchFilter.Radio, get = sources.stations) { copy(stations = it) }
    source(SearchFilter.Podcasts, get = sources.podcasts) { copy(podcasts = it) }
    launch {
        delay(MAIN_FIRST_MS)
        lock.withLock {
            waitedLong = true
            if (!mainDone) show()
        }
    }
}

private const val SOURCES = 6

/** How long the rest waits for the main catalog before it shows without it. */
internal const val MAIN_FIRST_MS = 2_500L

/** Some sources can take 20 seconds: by then nobody is waiting for them any more. */
internal const val OTHERS_TIMEOUT_MS = 12_000L
