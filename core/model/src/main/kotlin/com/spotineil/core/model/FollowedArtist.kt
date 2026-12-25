package com.spotineil.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** An artist the person follows on the phone, for new-album news. */
@Serializable
data class FollowedArtist(
    val name: String,
    val channelId: String? = null,
    val imageUrl: String? = null,
    val followedAt: Long = 0L,
    val lastCheckedAt: Long = 0L,
    /** Album/single ids already seen. Empty = first check still pending. */
    val knownReleaseIds: List<String> = emptyList(),
)

/** One new album or single found for a followed artist. */
@Serializable
data class NewRelease(
    val artist: String,
    val albumId: String,
    val title: String,
    val artworkUrl: String? = null,
    val releaseDate: String? = null,
    val foundAt: Long = 0L,
)

/** One album or single on an artist page, before comparing with the seen ids. */
data class ReleaseCandidate(
    val id: String,
    val title: String,
    val artworkUrl: String? = null,
    val releaseDate: String? = null,
)

object FollowedArtistFile {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }
    private val serializer = ListSerializer(FollowedArtist.serializer())

    fun encode(list: List<FollowedArtist>): String = json.encodeToString(serializer, list)

    fun decode(text: String): List<FollowedArtist> =
        runCatching { json.decodeFromString(serializer, text) }.getOrDefault(emptyList())
}

object NewReleaseFile {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }
    private val serializer = ListSerializer(NewRelease.serializer())

    fun encode(list: List<NewRelease>): String = json.encodeToString(serializer, list)

    fun decode(text: String): List<NewRelease> =
        runCatching { json.decodeFromString(serializer, text) }.getOrDefault(emptyList())
}

/**
 * Releases not seen before, dropping ones clearly older than the follow date. A missing or
 * unparsable release date is kept (YouTube often has none).
 */
fun detectNewReleases(
    knownIds: Set<String>,
    releases: List<ReleaseCandidate>,
    followedAtMs: Long,
): List<ReleaseCandidate> {
    val zone = ZoneId.systemDefault()
    val followDate = Instant.ofEpochMilli(followedAtMs).atZone(zone).toLocalDate()
    val earliest = followDate.minusDays(1)
    return releases.filter { r ->
        if (r.id in knownIds) return@filter false
        val date = parseYmd(r.releaseDate) ?: return@filter true
        !date.isBefore(earliest)
    }
}

private fun parseYmd(text: String?): LocalDate? {
    val s = text?.trim().orEmpty()
    if (s.length < 10) return null
    return runCatching { LocalDate.parse(s.take(10)) }.getOrNull()
}

/** The next local [hour]:00 (tomorrow when today's time already passed). */
fun nextReleaseCheckAtMs(nowMs: Long, hour: Int = 9): Long {
    val zone = ZoneId.systemDefault()
    val now = Instant.ofEpochMilli(nowMs).atZone(zone)
    var next = now.toLocalDate().atTime(LocalTime.of(hour.coerceIn(0, 23), 0))
    if (!next.isAfter(now.toLocalDateTime())) next = next.plusDays(1)
    return next.atZone(zone).toInstant().toEpochMilli()
}
