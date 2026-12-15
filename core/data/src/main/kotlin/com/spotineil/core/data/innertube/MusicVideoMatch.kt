package com.spotineil.core.data.innertube

import com.spotineil.core.model.MusicVideo
import java.text.Normalizer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A video in YouTube Music's "Videos" search results. */
internal data class VideoCandidate(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    /** Uploaded by the artist or label (not by a fan). */
    val official: Boolean,
)

/** The videos in a "Videos" search response, in order. */
internal fun videoCandidates(root: JsonElement): List<VideoCandidate> {
    val out = mutableListOf<VideoCandidate>()
    fun visit(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                (node["musicResponsiveListItemRenderer"] as? JsonObject)?.let { r -> candidate(r)?.let { out += it } }
                node.values.forEach(::visit)
            }
            is JsonArray -> node.forEach(::visit)
            else -> Unit
        }
    }
    visit(root)
    return out.distinctBy { it.id }
}

private fun candidate(renderer: JsonObject): VideoCandidate? {
    val id = text((renderer["playlistItemData"] as? JsonObject)?.get("videoId")) ?: return null
    val columns = (renderer["flexColumns"] as? JsonArray).orEmpty().map { column ->
        val c = (column as? JsonObject)?.get("musicResponsiveListItemFlexColumnRenderer") as? JsonObject
        ((c?.get("text") as? JsonObject)?.get("runs") as? JsonArray).orEmpty()
            .joinToString("") { run -> text((run as? JsonObject)?.get("text")).orEmpty() }
    }
    val title = columns.firstOrNull()?.trim()?.ifEmpty { null } ?: return null
    // "Artist • 84M views • 3:31", sometimes with "Video" in front.
    val parts = columns.getOrNull(1).orEmpty().split("•").map { it.trim() }.filter { it.isNotEmpty() }
    val artist = (if (parts.size > 2 && parts.first().equals("video", ignoreCase = true)) parts[1] else parts.firstOrNull()) ?: return null
    return VideoCandidate(id, title, artist, duration(parts.lastOrNull().orEmpty()), findType(renderer) == "MUSIC_VIDEO_TYPE_OMV")
}

private fun text(element: JsonElement?): String? = (element as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun findType(node: JsonElement): String? = when (node) {
    is JsonObject -> text(node["musicVideoType"]) ?: node.values.firstNotNullOfOrNull(::findType)
    is JsonArray -> node.firstNotNullOfOrNull(::findType)
    else -> null
}

private fun duration(text: String): Long {
    if (!Regex("""\d+(:\d{2}){1,2}""").matches(text)) return 0L
    return text.split(":").fold(0L) { total, part -> total * 60 + part.toLong() } * 1000
}

/**
 * The official music video of a song, or null when none of [candidates] surely is one. Only the
 * artist's own videos count, and only of this very song: no lyric, audio-only, visualizer, karaoke
 * or instrumental videos ever (not even when the song itself is that version — switching to
 * "Video" must show the music video or say there is none), and no live shows, remixes or other
 * versions unless the song itself is that version.
 */
internal fun pickMusicVideo(candidates: List<VideoCandidate>, title: String, artist: String, durationMs: Long): MusicVideo? {
    val wantedTitle = songName(title, artist)
    val wantedArtist = normalizeName(firstArtistOf(artist))
    if (wantedTitle.isEmpty() || wantedArtist.isEmpty()) return null
    val wantedWords = normalizeName(title).split(' ').toSet()
    return candidates
        .filter { it.official && it.durationMs > 0 }
        .filter { sameArtist(it.artist, wantedArtist) }
        .filter { c ->
            val words = normalizeName(c.title).split(' ').toSet()
            NOT_A_MUSIC_VIDEO.none { it in words }
        }
        .filter { c ->
            val words = normalizeName(c.title).split(' ').toSet()
            OTHER_VERSIONS.none { it in words && it !in wantedWords }
        }
        .filter { c -> songName(c.title, artist) == wantedTitle || quoted(c.title).any { normalizeName(it) == wantedTitle } }
        // Music videos can have a long intro or a story in between, but a teaser or a film isn't one.
        .filter { c -> durationMs <= 0 || c.durationMs in (durationMs * 7 / 10)..(durationMs * 5 / 2) }
        // sortedBy keeps YouTube's order among equals.
        .sortedBy { if (OFFICIAL_VIDEO.containsMatchIn(normalizeName(it.title))) 0 else 1 }
        .firstOrNull()
        ?.let { MusicVideo(it.id, it.title, it.artist, it.durationMs) }
}

/** Videos that are never the music video, whatever the song's own title says. */
private val NOT_A_MUSIC_VIDEO = setOf(
    "lyric", "lyrics", "audio", "visualizer", "visualiser", "karaoke", "instrumental",
)

private val OTHER_VERSIONS = setOf(
    "lyric", "lyrics", "audio", "visualizer", "visualiser", "live", "performance", "concert", "tour", "session", "sessions",
    "practice", "choreography", "dance", "fancam", "teaser", "trailer", "preview", "behind", "making", "interview", "reaction",
    "remix", "acoustic", "karaoke", "instrumental", "cover", "demo", "sped", "slowed", "nightcore", "8d", "vertical", "shorts",
    "commentary",
)

private val OFFICIAL_VIDEO = Regex("""\b(official (music |hd |4k )?video|music video|official mv|mv|m v)\b""")

/** Parts in brackets that don't change which song it is: "(feat. X)", "[Official Video]", "(Remastered 2011)". */
private val NOISE_IN_BRACKETS = Regex(
    """\b(feat|ft|featuring|with|prod|official|video|mv|m v|hd|hq|4k|uhd|remaster|remastered|explicit|clean|from)\b""",
)
private val BRACKETS = Regex("""[(\[（【]([^)\]）】]*)[)\]）】]""")
private val NOISE_AT_END = Regex("""\s+(official|music|video|mv|m v|hd|hq|4k|uhd)$""")
private val FEATURING = Regex("""\s+(feat\.?|ft\.?|featuring)\s.*$""", RegexOption.IGNORE_CASE)
private val REMASTERED = Regex("""\s+[-–—]\s+(\d{4}\s+)?remaster(ed)?(\s+\d{4})?.*$""", RegexOption.IGNORE_CASE)

/** Just the song's name, so "Artist - Song (Official Video)" and "Song (feat. X)" compare equal. */
internal fun songName(title: String, artist: String): String {
    val trimmed = BRACKETS.replace(title) { m -> if (NOISE_IN_BRACKETS.containsMatchIn(normalizeName(m.groupValues[1]))) " " else m.value }
        .replace(REMASTERED, "")
        .replace(FEATURING, "")
    var name = normalizeName(trimmed)
    while (true) {
        val shorter = NOISE_AT_END.replace(name, "")
        if (shorter == name) break
        name = shorter
    }
    // "Artist - Song": only when a dash says so (a song can start with its artist's name).
    val dashed = Regex("""^(.+?)\s+[-–—|:]\s+(.+)$""").find(trimmed.trim())
    if (dashed != null && sameArtist(dashed.groupValues[1], normalizeName(firstArtistOf(artist)))) {
        return songName(dashed.groupValues[2], "")
    }
    return name
}

private fun quoted(title: String): List<String> =
    Regex("""['‘’"“”「『]([^'‘’"“”」』]+)['‘’"“”」』]""").findAll(title).map { it.groupValues[1] }.toList()

private fun firstArtistOf(artist: String): String = artist.split(Regex("""\s*(,|&|;|\bfeat\.?|\bft\.?)\s*"""), limit = 2).first().trim()

private fun sameArtist(shown: String, wanted: String): Boolean {
    if (wanted.isEmpty()) return false
    return normalizeName(shown) == wanted ||
        shown.split(Regex("""\s*(,|&|;|\band\b|\bx\b)\s*""")).any { normalizeName(it) == wanted }
}

/** Lower case, without accents or punctuation: letters and digits of any alphabet with single spaces. */
internal fun normalizeName(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKD)
        .replace(Regex("""\p{Mn}+"""), "")
        .lowercase()
        .replace(Regex("""['’‘]"""), "")
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
        .trim()
