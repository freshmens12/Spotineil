package com.spotineil.core.player.video

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

/**
 * Music always comes first. Music videos use the same internet connection, and when the song can't
 * load in time it stops or is even skipped. So while the song is running low, they wait.
 */
internal object MusicFirst {
    /** Less music than this ready to play, while more is still loading, is too little. */
    const val ENOUGH_MS = 12_000L

    /** A video never waits longer than this at a time (the song may have stopped for another reason). */
    private const val MOST_WAIT_MS = 15_000L
    private const val CHECK_MS = 250L

    /** Whether the song needs the internet more than a video does. */
    fun needsInternet(isLoading: Boolean, isWaiting: Boolean, readyMs: Long): Boolean =
        isLoading && (isWaiting || readyMs < ENOUGH_MS)

    /** Waits until there is enough music ready. */
    suspend fun await(needsInternet: suspend () -> Boolean = { withContext(Dispatchers.Main) { SongClock.needsInternet() } }) {
        var waited = 0L
        while (waited < MOST_WAIT_MS && needsInternet()) {
            delay(CHECK_MS)
            waited += CHECK_MS
        }
    }
}

/** Only asks for each next part of this stream when there is enough music ready. */
internal fun <T> Flow<T>.musicFirst(await: suspend () -> Unit = { MusicFirst.await() }): Flow<T> = flow {
    await()
    collect { part ->
        emit(part)
        await()
    }
}
