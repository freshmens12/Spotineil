package com.spotineil.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** An artist or a song kept out of radio, "Play similar" and the automatic queue. */
@Serializable
data class AutoplayBlock(
    val artist: String = "",
    val mediaId: String = "",
    val title: String = "",
    val addedAt: Long = 0L,
)

/** Trim, lowercase, first artist before a comma — the same key the play log uses. */
fun blockedArtistKey(name: String): String = name.substringBefore(',').trim().lowercase()

object AutoplayBlockFile {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false; encodeDefaults = true }
    private val serializer = ListSerializer(AutoplayBlock.serializer())

    fun encode(list: List<AutoplayBlock>): String = json.encodeToString(serializer, list)

    fun decode(text: String): List<AutoplayBlock> =
        runCatching { json.decodeFromString(serializer, text) }.getOrDefault(emptyList())
}

/**
 * Drops a song when its media id matches a song block, or when its artist matches an artist
 * block. A song block also carries its artist name, so only blocks without a media id count as
 * artist blocks.
 */
fun <T> List<T>.filterBlocked(
    blocks: List<AutoplayBlock>,
    artist: (T) -> String,
    mediaId: (T) -> String,
): List<T> {
    if (blocks.isEmpty()) return this
    val ids = blocks.mapNotNull { block -> block.mediaId.trim().takeIf { it.isNotEmpty() } }.toSet()
    val artists = blocks
        .filter { it.mediaId.isBlank() }
        .map { blockedArtistKey(it.artist) }
        .filter { it.isNotEmpty() }
        .toSet()
    return filter { item ->
        val id = mediaId(item)
        if (id.isNotBlank() && id in ids) return@filter false
        val key = blockedArtistKey(artist(item))
        key.isEmpty() || key !in artists
    }
}
