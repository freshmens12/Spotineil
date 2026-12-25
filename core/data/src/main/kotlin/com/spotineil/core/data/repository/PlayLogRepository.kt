package com.spotineil.core.data.repository

import com.spotineil.core.data.db.PlayCountRow
import com.spotineil.core.data.db.PlayLogDao
import com.spotineil.core.data.db.PlayLogEntity
import com.spotineil.core.model.PlayableMedia
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json

/** A song with how often (and how long) it was played in a period. */
data class SongStat(val media: PlayableMedia, val plays: Int, val listenedMs: Long)

/** An artist with how often they were played; [artworkUrl] comes from one of their songs. */
data class ArtistStat(val name: String, val plays: Int, val listenedMs: Long, val artworkUrl: String?)

/** "Spotineil Wrapped" for a period. */
data class ListeningSummary(
    val minutes: Long,
    val songCount: Int,
    val topSongs: List<SongStat>,
    val topArtists: List<ArtistStat>,
)

/** How long one day was listened to, for the listening map. */
data class DayMinutes(val date: java.time.LocalDate, val minutes: Long)

/** One logged listen with its song decoded, for the daily timeline. */
data class TimelineEntry(val media: PlayableMedia, val playedAt: Long, val listenedMs: Long)

/** The songs played inside one "On this day" window. */
data class OnThisDaySongs(val window: com.spotineil.core.model.OnThisDayWindow, val songs: List<SongStat>)

/** One year of listening, for the year-by-year comparison. */
data class YearListening(
    val year: Int,
    val minutes: Long,
    val songs: Int,
    val topArtist: String?,
    val topArtistPlays: Int,
)

/**
 * Every listen of at least [MIN_LISTEN_MS], kept on the phone. Feeds Wrapped, the listening map
 * and the "made for you" shelves on Home (top artists, rediscover).
 */
@Singleton
class PlayLogRepository @Inject constructor(
    private val dao: PlayLogDao,
    private val json: Json,
) {
    /** Logs one listen of [media]; short listens (skips) are not counted. */
    suspend fun record(media: PlayableMedia, listenedMs: Long) {
        if (listenedMs < MIN_LISTEN_MS || media.isLive) return
        dao.insert(
            PlayLogEntity(
                mediaId = media.mediaId,
                artist = media.artist.substringBefore(',').trim(),
                json = json.encodeToString(PlayableMedia.serializer(), media),
                playedAt = System.currentTimeMillis(),
                listenedMs = listenedMs,
            ),
        )
    }

    suspend fun summary(sinceMs: Long): ListeningSummary = ListeningSummary(
        minutes = dao.listenedSince(sinceMs) / 60_000,
        songCount = dao.distinctSongsSince(sinceMs),
        topSongs = topSongs(sinceMs, 5),
        topArtists = topArtists(sinceMs, 5),
    )

    suspend fun topSongs(sinceMs: Long, limit: Int): List<SongStat> = dao.topSongs(sinceMs, limit).mapNotNull { it.toStat() }

    suspend fun topArtists(sinceMs: Long, limit: Int): List<ArtistStat> = dao.topArtists(sinceMs, limit).map { row ->
        ArtistStat(row.artist, row.plays, row.listenedMs, decode(row.json)?.artworkUrl)
    }

    /** Minutes listened on each day since [sinceMs] (newest last). Days with no listening are left out. */
    suspend fun dailyMinutes(sinceMs: Long = 0L): List<DayMinutes> {
        val zone = java.time.ZoneId.systemDefault()
        val totals = HashMap<java.time.LocalDate, Long>()
        dao.playsSince(sinceMs).forEach { row ->
            val day = java.time.Instant.ofEpochMilli(row.playedAt).atZone(zone).toLocalDate()
            totals[day] = (totals[day] ?: 0L) + row.listenedMs
        }
        return totals.map { DayMinutes(it.key, it.value / 60_000) }.sortedBy { it.date }
    }

    /** Every year with listening, newest first: minutes, songs and the artist played most. */
    suspend fun years(): List<YearListening> {
        val zone = java.time.ZoneId.systemDefault()
        return dao.playsSince(0L)
            .groupBy { java.time.Instant.ofEpochMilli(it.playedAt).atZone(zone).toLocalDate().year }
            .map { (year, rows) ->
                val artist = rows.filter { it.artist.isNotBlank() }
                    .groupingBy { it.artist }
                    .eachCount()
                    .maxByOrNull { it.value }
                YearListening(
                    year = year,
                    minutes = rows.sumOf { it.listenedMs } / 60_000,
                    songs = rows.distinctBy { it.mediaId }.size,
                    topArtist = artist?.key,
                    topArtistPlays = artist?.value ?: 0,
                )
            }
            .sortedByDescending { it.year }
    }

    /** Songs you played a lot but not in the last [quietDays] days. */
    suspend fun forgotten(quietDays: Int, limit: Int): List<SongStat> =
        dao.forgotten(System.currentTimeMillis() - quietDays * DAY_MS, minPlays = 2, limit = limit).mapNotNull { it.toStat() }

    /**
     * Songs played on this date last year and last month (same windows as onThisDayWindows),
     * grouped by song, most played first. Empty windows stay in the list. Podcasts are left out.
     */
    suspend fun onThisDay(today: java.time.LocalDate = java.time.LocalDate.now()): List<OnThisDaySongs> =
        com.spotineil.core.model.onThisDayWindows(today).map { window ->
            val rows = entriesBetween(window.startMs, window.endMs).filterNot { it.media.isEpisode }
            val songs = rows.groupBy { it.media.mediaId }
                .map { (_, plays) ->
                    val last = plays.maxOf { it.playedAt }
                    SongStat(plays.first().media, plays.size, plays.sumOf { it.listenedMs }) to last
                }
                .sortedWith(compareByDescending<Pair<SongStat, Long>> { it.first.plays }.thenByDescending { it.second })
                .take(30)
                .map { it.first }
            OnThisDaySongs(window, songs)
        }

    /** Every logged listen between [startMs] and [endMs] (exclusive), oldest first, songs decoded. */
    suspend fun entriesBetween(startMs: Long, endMs: Long): List<TimelineEntry> =
        dao.entriesBetween(startMs, endMs).mapNotNull { row ->
            decode(row.json)?.let { TimelineEntry(it, row.playedAt, row.listenedMs) }
        }

    /** When each song was last played (at least 30 s), by media id. For download tidying. */
    suspend fun lastPlayedAt(): Map<String, Long> =
        dao.playsSince(0L).groupBy({ it.mediaId }, { it.playedAt }).mapValues { (_, times) -> times.max() }

    private fun PlayCountRow.toStat(): SongStat? = decode(json)?.let { SongStat(it, plays, listenedMs) }

    private fun decode(s: String): PlayableMedia? = runCatching { json.decodeFromString(PlayableMedia.serializer(), s) }.getOrNull()

    companion object {
        const val MIN_LISTEN_MS = 30_000L
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
