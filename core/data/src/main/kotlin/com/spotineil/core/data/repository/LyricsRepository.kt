package com.spotineil.core.data.repository

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.TranscriptCue
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.transcriptCues
import com.spotineil.core.data.db.LyricsDao
import com.spotineil.core.data.db.LyricsEntity
import com.spotineil.core.data.lyrics.LrcParser
import com.spotineil.core.model.LyricLine
import com.spotineil.core.model.Lyrics
import com.spotineil.core.model.SpotineilException
import com.spotineil.core.network.api.LrclibApi
import com.spotineil.core.network.apiCall
import com.spotineil.core.network.auth.Clock
import com.spotineil.core.network.model.LrclibTrackDto
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToLong

data class LyricsQuery(
    val trackName: String,
    val artistName: String,
    val albumName: String?,
    val durationMs: Long,
    /** Bare YouTube video id, for the caption-transcript fallback when LRCLIB has nothing. */
    val videoId: String? = null,
) {
    val cacheKey: String
        get() = listOf(trackName, artistName, albumName.orEmpty(), (durationMs / 1000).toString())
            .joinToString("|") { it.trim().lowercase() }
}

interface LyricsRepository {
    /**
     * Returns lyrics or `null` when nothing has them. LRCLIB first (cleanest lines), then —
     * when the query carries a YouTube video id — the video's caption transcript as a
     * fallback, so songs LRCLIB lacks still get timed lines on most screens.
     */
    suspend fun lyrics(query: LyricsQuery): Lyrics?
}

/** Caption lines that carry no words: music/nostalgia markers instead of a lyric. */
private val captionNoise = setOf(
    "[music]", "(music)", "music", "♪", "[applause]", "[laughter]", "[intro music]", "[outro music]",
)

/** Turns transcript cues into lyric lines: one line per cue part, noise and repeats dropped. */
internal fun captionCuesToLines(cues: List<TranscriptCue>): List<LyricLine> {
    val out = mutableListOf<LyricLine>()
    for (cue in cues) {
        cue.text.split('\n').forEach { raw ->
            val text = raw.trim().replace(Regex("\\s+"), " ")
            if (text.isEmpty() || text.lowercase() in captionNoise) return@forEach
            if (out.lastOrNull()?.text == text) return@forEach
            out += LyricLine(timeMs = cue.startMs.coerceAtLeast(0), text = text)
        }
    }
    return out
}

/** Renders timed lines back to LRC text, so caption lyrics cache exactly like LRCLIB's. */
internal fun lyricLinesToLrc(lines: List<LyricLine>): String = lines.joinToString("\n") { line ->
    val totalSeconds = line.timeMs / 1_000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val centis = (line.timeMs % 1_000) / 10
    "[%02d:%02d.%02d]%s".format(minutes, seconds, centis, line.text)
}

/** Lowercases and strips bracketed extras ("(Official Video)", "[Remastered]") for matching. */
internal fun normalizeLyricTitle(title: String): String = title
    .lowercase()
    .replace(Regex("""\s*[\(\[][^\)\]]*[\)\]]"""), " ")
    .replace(Regex("""\s+(feat\.?|ft\.?)\s+.*$"""), " ")
    .replace(Regex("""[^a-z0-9]+"""), " ")
    .trim()
    .replace(Regex("\\s+"), " ")

/** Artist matching the same way: first named artist, punctuation removed. */
internal fun normalizeLyricArtist(artist: String): String = artist
    .lowercase()
    .substringBefore(',')
    .replace(Regex("""[^a-z0-9]+"""), " ")
    .trim()
    .replace(Regex("\\s+"), " ")

/** Title/artist spellings worth searching LRCLIB with, cleanest variants included once. */
internal fun lyricSearchVariants(query: LyricsQuery): List<Pair<String, String>> {
    val titles = linkedSetOf(query.trackName.trim(), cleanLyricTitle(query.trackName))
    val artists = linkedSetOf(query.artistName.trim(), query.artistName.substringBefore(',').trim())
    val variants = mutableListOf<Pair<String, String>>()
    for (title in titles) {
        for (artist in artists) {
            if (title.isNotEmpty() && artist.isNotEmpty() && (title to artist) !in variants) {
                variants += title to artist
            }
        }
    }
    return variants
}

/** The title without bracketed extras or a trailing feat. segment (a search variant only). */
private fun cleanLyricTitle(title: String): String = title
    .replace(Regex("""\s*[\(\[][^\)\]]*[\)\]]"""), " ")
    .replace(Regex("""\s+(feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE), " ")
    .trim()
    .replace(Regex("\\s+"), " ")

/**
 * Picks the best LRCLIB candidate for [query]: synced lines first, then title/artist
 * agreement, then closest duration. A 5 s window (not 2 s) so YouTube's own lengths —
 * off by an intro or outro — still match; anything further out is a different recording.
 */
internal fun pickLyricsCandidate(candidates: List<LrclibTrackDto>, query: LyricsQuery): LrclibTrackDto? {
    val targetS = query.durationMs / 1000.0
    val wantTitle = normalizeLyricTitle(query.trackName)
    val wantArtist = query.artistName.substringBefore(',').trim().lowercase()
    fun score(candidate: LrclibTrackDto): Int {
        var score = 0
        if (!candidate.syncedLyrics.isNullOrBlank()) score += 4
        val title = normalizeLyricTitle(candidate.trackName.orEmpty())
        if (title == wantTitle && title.isNotEmpty()) score += 4
        else if (title.isNotEmpty() && (title in wantTitle || wantTitle in title)) score += 2
        val artist = candidate.artistName.orEmpty().lowercase()
        if (artist.isNotEmpty() && wantArtist.isNotEmpty() && (artist in wantArtist || wantArtist in artist)) score += 2
        return score
    }
    return candidates
        .filter { it.hasContent() }
        .filter { c -> val d = c.duration; d == null || targetS <= 0 || abs(d - targetS) <= CANDIDATE_DURATION_TOLERANCE_S }
        .sortedWith(
            compareByDescending<LrclibTrackDto> { score(it) }
                .thenBy { abs((it.duration ?: targetS) - targetS) },
        )
        .firstOrNull()
}

private const val CANDIDATE_DURATION_TOLERANCE_S = 5.0

private fun LrclibTrackDto.hasContent() =
    instrumental || !syncedLyrics.isNullOrBlank() || !plainLyrics.isNullOrBlank()

/**
 * Lyrics from LRCLIB (https://lrclib.net), matched by track, artist, album and duration:
 * /get first, then /search over cleaned title/artist variants scored by
 * [pickLyricsCandidate]. When LRCLIB has nothing, the YouTube video's caption transcript
 * (through innertubex, no account) becomes the timed lines. Results, including "not found",
 * are cached in Room; caption lines are stored as generated LRC in the same row. The
 * [innerTube] client is nullable only so unit tests can run without one.
 */
@Singleton
class DefaultLyricsRepository @Inject constructor(
    private val api: LrclibApi,
    private val dao: LyricsDao,
    private val clock: Clock,
    private val innerTube: InnerTube?,
) : LyricsRepository {

    override suspend fun lyrics(query: LyricsQuery): Lyrics? {
        dao.get(query.cacheKey)?.let { cached ->
            val fresh = !cached.notFound || clock.now() - cached.updatedAt < NOT_FOUND_TTL_MS
            if (fresh) {
                return if (cached.notFound) null else LrcParser.toLyrics(cached.synced, cached.plain, cached.instrumental)
            }
        }
        val match = exactMatch(query) ?: searchMatch(query)
        if (match != null) {
            dao.upsert(
                LyricsEntity(
                    trackKey = query.cacheKey,
                    synced = match.syncedLyrics,
                    plain = match.plainLyrics,
                    instrumental = match.instrumental,
                    notFound = false,
                    updatedAt = clock.now(),
                ),
            )
            return LrcParser.toLyrics(match.syncedLyrics, match.plainLyrics, match.instrumental)
        }
        val captions = captionLyrics(query.videoId)
        if (captions != null) {
            dao.upsert(
                LyricsEntity(
                    trackKey = query.cacheKey,
                    synced = lyricLinesToLrc(captions.lines),
                    plain = null,
                    instrumental = false,
                    notFound = false,
                    updatedAt = clock.now(),
                ),
            )
            return captions
        }
        dao.upsert(
            LyricsEntity(
                trackKey = query.cacheKey,
                synced = null,
                plain = null,
                instrumental = false,
                notFound = true,
                updatedAt = clock.now(),
            ),
        )
        return null
    }

    /** Timed lines from the video's caption transcript, or null when it has none worth showing. */
    private suspend fun captionLyrics(videoId: String?): Lyrics? {
        val tube = innerTube ?: return null
        val id = videoId?.takeIf { it.isNotBlank() } ?: return null
        val cues = runCatching { tube.transcriptCues(YouTubeClient.WEB_REMIX, id) }.getOrNull() ?: return null
        val lines = captionCuesToLines(cues)
        if (lines.size < MIN_CAPTION_LINES) return null
        return Lyrics(lines = lines, isSynced = true, source = CAPTION_SOURCE)
    }

    private suspend fun exactMatch(q: LyricsQuery): LrclibTrackDto? = try {
        apiCall {
            api.get(
                trackName = q.trackName,
                artistName = q.artistName,
                albumName = q.albumName?.takeIf { it.isNotBlank() },
                durationSeconds = (q.durationMs / 1000.0).roundToLong().takeIf { it > 0 },
            )
        }.takeIf { it.hasContent() }
    } catch (e: SpotineilException.NotFound) {
        null
    }

    private suspend fun searchMatch(q: LyricsQuery): LrclibTrackDto? {
        val seen = mutableSetOf<String>()
        val candidates = lyricSearchVariants(q).flatMap { (title, artist) ->
            val found = try {
                apiCall { api.search(trackName = title, artistName = artist) }
            } catch (e: SpotineilException.NotFound) {
                emptyList()
            }
            found.filter { candidate ->
                seen.add("${candidate.trackName}|${candidate.artistName}|${candidate.duration}")
            }
        }
        return pickLyricsCandidate(candidates, q)
    }

    private companion object {
        const val NOT_FOUND_TTL_MS = 24 * 60 * 60 * 1000L
        const val MIN_CAPTION_LINES = 3
        const val CAPTION_SOURCE = "YouTube captions"
    }
}
