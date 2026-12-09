package com.spotineil.core.data.repository

import com.spotineil.core.data.db.PlayLogDao
import com.spotineil.core.data.db.SpotineilDatabase
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.SmartPlaylist
import com.spotineil.core.network.auth.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SmartPlaylistRepository @Inject constructor(
    private val db: SpotineilDatabase,
    private val playLog: PlayLogRepository,
    private val clock: Clock,
) {
    private val libraryDao = db.libraryDao()
    private val playLogDao = db.playLogDao()

    /** All available smart playlists */
    val allPlaylists: List<SmartPlaylist> = SmartPlaylist.all

    /** Get tracks for a specific smart playlist */
    suspend fun getTracks(playlist: SmartPlaylist, limit: Int = 100): List<PlayableMedia> = when (playlist) {
        SmartPlaylist.RecentlyAdded -> getRecentlyAdded(limit)
        SmartPlaylist.NeverPlayed -> getNeverPlayed(limit)
        SmartPlaylist.TopOfMonth -> getTopOfPeriod(periodStartMs = startOfMonth(), limit = limit)
        SmartPlaylist.TopOfYear -> getTopOfPeriod(periodStartMs = startOfYear(), limit = limit)
        SmartPlaylist.TopAllTime -> getTopOfPeriod(periodStartMs = 0, limit = limit)
        SmartPlaylist.ForgottenGems -> getForgottenGems(limit)
    }

    /** Songs added to library most recently */
    private suspend fun getRecentlyAdded(limit: Int): List<PlayableMedia> {
        val items = libraryDao.all("Track") // Track type
        return items.take(limit).mapNotNull { it.toPlayableMedia() }
    }

    /** Songs in library never played (not in play_log) */
    private suspend fun getNeverPlayed(limit: Int): List<PlayableMedia> {
        val playedMediaIds = playLogDao.allPlayedMediaIds()
        val allTracks = libraryDao.all("Track")
        return allTracks
            .filter { it.id !in playedMediaIds }
            .take(limit)
            .mapNotNull { it.toPlayableMedia() }
    }

    /** Top songs in a given period */
    private suspend fun getTopOfPeriod(periodStartMs: Long, limit: Int): List<PlayableMedia> {
        val summary = playLog.summary(periodStartMs)
        return summary.topSongs.take(limit).map { it.media }
    }

    /** Forgotten gems: played at least 2 times before 30 days ago, but not since */
    private suspend fun getForgottenGems(limit: Int): List<PlayableMedia> {
        val forgotten = playLog.forgotten(quietDays = 30, limit = limit)
        return forgotten.map { it.media }
    }

    /** Start of current month in milliseconds */
    private fun startOfMonth(): Long {
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.DAY_OF_MONTH, 1)
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /** Start of current year in milliseconds */
    private fun startOfYear(): Long {
        val cal = java.util.Calendar.getInstance()
        cal.set(java.util.Calendar.DAY_OF_YEAR, 1)
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}

// Extension to convert LibraryItemEntity to PlayableMedia
private fun com.spotineil.core.data.db.LibraryItemEntity.toPlayableMedia(): PlayableMedia? {
    return com.spotineil.core.model.PlayableMedia(
        mediaId = id,
        uri = uri,
        title = name,
        artist = creator,
        album = subtitle,
        artworkUrl = imageUrl,
    )
}