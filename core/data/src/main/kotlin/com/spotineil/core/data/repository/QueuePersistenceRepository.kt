package com.spotineil.core.data.repository

import com.spotineil.core.data.cache.JsonCache
import com.spotineil.core.model.PlaybackQueue
import com.spotineil.core.model.PlaybackSource
import com.spotineil.core.model.QueueItem
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

@Serializable
data class PersistedQueue(
    val source: PlaybackSource,
    val queue: PlaybackQueue,
    /** Where the song had got to, so it can carry on from the same place. */
    val positionMs: Long = 0,
    val savedAt: Long = System.currentTimeMillis(),
)

/**
 * Persists the current playback queue + position so it can be restored on cold start.
 * Works for any playback source (Local, Spotify App Remote, Spotify Connect).
 * Uses the same JsonCache as YouTubeSessionStore.
 */
@Singleton
class QueuePersistenceRepository @Inject constructor(private val cache: JsonCache) {

    private val KEY = "playback:queue"

    private val serializer: KSerializer<PersistedQueue> = PersistedQueue.serializer()

    val persistedQueue: Flow<PersistedQueue?> = cache.observe(KEY, serializer)
        .map { it?.takeIf { it.queue.current != null } }

    suspend fun load(): PersistedQueue? = cache.get(KEY, serializer)
        ?.takeIf { it.queue.current != null }

    suspend fun save(source: PlaybackSource, queue: PlaybackQueue, positionMs: Long = 0) {
        if (queue.current == null) return cache.remove(KEY)
        cache.put(KEY, serializer, PersistedQueue(source, queue, positionMs.coerceAtLeast(0)))
    }

    suspend fun clear() = cache.remove(KEY)
}