package com.spotineil.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One song that played in a party, with who added it and when it started. */
data class PartyRecapPlayed(
    val media: PlayableMedia,
    val addedBy: String?,
    val playedAt: String,
)

/** A party that ended: the room, the people, and the songs that played, in order. */
data class PartyRecap(
    val code: String,
    val name: String,
    val endedAt: String,
    val host: String,
    val members: List<String>,
    val played: List<PartyRecapPlayed>,
)

@Serializable
private data class PartyRecapWire(
    val code: String = "",
    val name: String = "",
    val ended_at: String = "",
    val host: String = "",
    val members: List<String> = emptyList(),
    val played: List<PartyRecapPlayedWire> = emptyList(),
)

@Serializable
private data class PartyRecapPlayedWire(
    val track: String = "",
    val added_by: String? = null,
    val played_at: String = "",
)

private val recapJson = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

/**
 * Decodes the panel's recap answer. Songs are decoded the same safe way as party snapshots:
 * only stream addresses (never a local file path) are kept. Returns null when the answer is
 * not a recap.
 */
fun decodePartyRecap(text: String): PartyRecap? {
    val wire = runCatching { recapJson.decodeFromString(PartyRecapWire.serializer(), text) }.getOrNull()
        ?: return null
    val played = wire.played.mapNotNull { item ->
        val media = runCatching { recapJson.decodeFromString(PlayableMedia.serializer(), item.track) }.getOrNull()
            ?.takeIf { it.uri.startsWith("ytmusic:") || it.uri.startsWith("http") }
            ?: return@mapNotNull null
        PartyRecapPlayed(media = media, addedBy = item.added_by, playedAt = item.played_at)
    }
    return PartyRecap(
        code = wire.code,
        name = wire.name,
        endedAt = wire.ended_at,
        host = wire.host,
        members = wire.members,
        played = played,
    )
}

/**
 * Who added the most songs in the party: name plus count, highest count first, ties sorted
 * by name. Songs with no known adder are skipped. At most [limit] entries.
 */
fun recapTopAdders(played: List<PartyRecapPlayed>, limit: Int = 5): List<Pair<String, Int>> {
    if (limit <= 0) return emptyList()
    return played
        .mapNotNull { it.addedBy?.trim()?.takeIf { name -> name.isNotEmpty() } }
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(limit)
        .map { it.key to it.value }
}
