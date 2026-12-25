package com.spotineil.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Rules for a smart playlist the person made. All fields are optional; empty rules match every
 * saved song. Songs are worked out on the phone each time the playlist opens — nothing is stored.
 */
@Serializable
data class SmartPlaylistRules(
    /** Case-insensitive "contains" on the artist name. Blank = any. */
    val artist: String? = null,
    /** Year the song was added to Liked Songs or a playlist. Null = any. */
    val addedYear: Int? = null,
    /** Only songs played in the last N days (0 or null = ignore). */
    val playedWithinDays: Int? = null,
    /** Only songs NOT played in the last N days (0 or null = ignore). */
    val notPlayedWithinDays: Int? = null,
    /** Shortest song length in seconds (0 or null = ignore). */
    val minDurationSec: Int? = null,
    /** Longest song length in seconds (0 or null = ignore). */
    val maxDurationSec: Int? = null,
)

/** A smart playlist made by the person. [id] is a UUID. */
@Serializable
data class CustomSmartPlaylist(
    val id: String,
    val name: String,
    val createdAt: Long,
    val rules: SmartPlaylistRules = SmartPlaylistRules(),
)

/** JSON file for the custom smart playlists, kept in a DataStore like the saved EQ curves. */
object CustomSmartPlaylistFile {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val listSerializer = ListSerializer(CustomSmartPlaylist.serializer())

    fun encode(list: List<CustomSmartPlaylist>): String = json.encodeToString(listSerializer, list)

    /** The playlists in [text]; an unreadable or old file gives an empty list. */
    fun decode(text: String): List<CustomSmartPlaylist> =
        runCatching { json.decodeFromString(listSerializer, text) }.getOrDefault(emptyList())
}

/** One saved song with the facts the rules look at. */
data class SmartPlaylistCandidate(
    val media: PlayableMedia,
    val addedAtMs: Long,
    /** Null = never played. */
    val lastPlayedAtMs: Long?,
)

private const val DAY_MS = 24L * 60 * 60 * 1000

/**
 * Picks the songs that match [rules], in the order of [candidates] (newest added first when
 * built from the library), up to [limit]. Rules combine with AND; empty rules match all.
 */
fun filterSmartPlaylist(
    candidates: List<SmartPlaylistCandidate>,
    rules: SmartPlaylistRules,
    nowMs: Long,
    limit: Int = 100,
): List<PlayableMedia> {
    if (limit <= 0) return emptyList()
    val artist = rules.artist?.trim().orEmpty()
    val playedWithin = rules.playedWithinDays?.takeIf { it > 0 }
    val notPlayedWithin = rules.notPlayedWithinDays?.takeIf { it > 0 }
    val minDuration = rules.minDurationSec?.takeIf { it > 0 }
    val maxDuration = rules.maxDurationSec?.takeIf { it > 0 }
    return candidates.asSequence()
        .filter { c ->
            val m = c.media
            val yearOk = rules.addedYear == null || addedYearOf(c.addedAtMs) == rules.addedYear
            val artistOk = artist.isEmpty() || m.artist.contains(artist, ignoreCase = true)
            val playedOk = playedWithin == null ||
                (c.lastPlayedAtMs != null && c.lastPlayedAtMs >= nowMs - playedWithin * DAY_MS)
            val notPlayedOk = notPlayedWithin == null ||
                c.lastPlayedAtMs == null || c.lastPlayedAtMs < nowMs - notPlayedWithin * DAY_MS
            // A song of unknown length skips both duration checks.
            val seconds = m.durationMs / 1000
            val minOk = minDuration == null || m.durationMs <= 0 || seconds >= minDuration
            val maxOk = maxDuration == null || m.durationMs <= 0 || seconds <= maxDuration
            yearOk && artistOk && playedOk && notPlayedOk && minOk && maxOk
        }
        .map { it.media }
        .take(limit)
        .toList()
}

private fun addedYearOf(epochMs: Long): Int =
    java.time.Instant.ofEpochMilli(epochMs).atZone(java.time.ZoneId.systemDefault()).year
