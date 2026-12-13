package com.spotineil.core.model

/**
 * One lyric line the listener saved into their personal collection (long-press a line in the
 * lyrics panel → Save line). [mediaJson] is the song's PlayableMedia JSON, so a saved line can
 * play its song again; null for lines whose song could not be kept.
 */
@kotlinx.serialization.Serializable
data class SavedLyricLine(
    val text: String,
    /** The line's own timestamp in the song, in milliseconds. */
    val timeMs: Long,
    val title: String,
    val artist: String,
    val artworkUrl: String? = null,
    /** The song's stable id (its uri), also the saved-lines grouping key. */
    val mediaId: String,
    val mediaJson: String? = null,
    /** When the line was saved (epoch ms); doubles as the entry's identity for deleting. */
    val createdAtEpochMs: Long,
)

/** The JSON behind the personal lyrics collection, kept like [EqPresetFile]. */
object SavedLyricLinesFile {
    private val json = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val listSerializer =
        kotlinx.serialization.builtins.ListSerializer(SavedLyricLine.serializer())

    fun encode(lines: List<SavedLyricLine>): String =
        json.encodeToString(listSerializer, lines.mapNotNull { it.sanitized() })

    fun decode(text: String): List<SavedLyricLine> = runCatching {
        json.decodeFromString(listSerializer, text.trim())
    }.getOrNull().orEmpty().mapNotNull { it.sanitized() }
}

private fun SavedLyricLine.sanitized(): SavedLyricLine? {
    val cleanText = text.trim()
    if (cleanText.isEmpty() || mediaId.isBlank()) return null
    return copy(text = cleanText.take(500), title = title.take(200), artist = artist.take(200))
}
