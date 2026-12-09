package com.spotineil.core.data.repository

import com.spotineil.core.common.ApplicationScope
import com.spotineil.core.data.db.PodcastEpisodeStateDao
import com.spotineil.core.data.db.PodcastEpisodeStateEntity
import com.spotineil.core.data.db.PodcastShowSpeedDao
import com.spotineil.core.data.db.PodcastShowSpeedEntity
import com.spotineil.core.model.EpisodeProgress
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * How far the listener got into each podcast episode, and how fast they like each show played.
 * Kept on the phone only. Episodes are keyed by the show's feed plus the episode id, so two shows
 * that happen to use the same episode id never mix.
 */
@Singleton
class PodcastPlaybackRepository @Inject constructor(
    private val episodeStateDao: PodcastEpisodeStateDao,
    private val showSpeedDao: PodcastShowSpeedDao,
    @ApplicationScope scope: CoroutineScope,
) {
    /** An episode counts as finished once this little is left. */
    private val nearEndMs = 30_000L

    private val _speeds = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** Every per-show speed the listener has set, so the player can read one without waiting. */
    val showSpeeds: StateFlow<Map<String, Float>> = _speeds.asStateFlow()

    init {
        scope.launch {
            showSpeedDao.observeAll().collect { rows ->
                _speeds.value = rows.associate { it.feedUrl to it.speed }
            }
        }
    }

    /** How far into every episode of [feedUrl] the listener got, by episode id. */
    fun progress(feedUrl: String): Flow<Map<String, EpisodeProgress>> =
        episodeStateDao.observeAll(feedUrl).map { rows ->
            rows.associate {
                it.episodeId to EpisodeProgress(it.positionMs, it.durationMs, it.isFinished)
            }
        }

    suspend fun progressOf(feedUrl: String, episodeId: String): EpisodeProgress? =
        episodeStateDao.get(feedUrl, episodeId)
            ?.let { EpisodeProgress(it.positionMs, it.durationMs, it.isFinished) }

    /**
     * Remember where an episode got to. An episode left in its last half minute is marked
     * finished, so the list shows "Played" instead of a nearly full bar.
     */
    suspend fun savePosition(feedUrl: String, episodeId: String, positionMs: Long, durationMs: Long) {
        if (positionMs < 3_000) return
        val finished = durationMs > 0 && positionMs >= durationMs - nearEndMs
        episodeStateDao.upsert(
            PodcastEpisodeStateEntity(
                feedUrl = feedUrl,
                episodeId = episodeId,
                positionMs = positionMs,
                isFinished = finished,
                durationMs = durationMs,
            )
        )
    }

    /** Mark an episode played, or put it back to unplayed. */
    suspend fun setFinished(feedUrl: String, episodeId: String, finished: Boolean, durationMs: Long) {
        episodeStateDao.upsert(
            PodcastEpisodeStateEntity(
                feedUrl = feedUrl,
                episodeId = episodeId,
                positionMs = if (finished) durationMs else 0,
                isFinished = finished,
                durationMs = durationMs,
            )
        )
    }

    suspend fun forget(feedUrl: String, episodeId: String) = episodeStateDao.delete(feedUrl, episodeId)

    /** The speed for one show, or null when the listener hasn't chosen one. */
    fun speedFor(feedUrl: String?): Float? = feedUrl?.let { _speeds.value[it] }

    fun observeShowSpeed(feedUrl: String): Flow<Float?> = showSpeedDao.observe(feedUrl).map { it?.speed }

    /** Set the speed for a show. Passing null goes back to the app-wide podcast speed. */
    suspend fun setShowSpeed(feedUrl: String, speed: Float?) {
        if (speed == null) showSpeedDao.delete(feedUrl)
        else showSpeedDao.upsert(PodcastShowSpeedEntity(feedUrl, speed.coerceIn(0.5f, 3f)))
    }
}
