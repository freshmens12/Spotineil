package com.spotineil.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * One playlist in a file: its name and its songs exactly as they are on this phone. There is no
 * account, so this is how a playlist moves to another phone (or to a friend).
 */
@Serializable
data class PortablePlaylist(
    val format: Int = 1,
    val name: String = "",
    val songs: List<PlayableMedia> = emptyList(),
)

/** Reads and writes a playlist file: Spotineil's own JSON, or an M3U any player understands. */
object PortablePlaylistFile {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    private val songsSerializer = ListSerializer(PlayableMedia.serializer())

    fun encodeJson(name: String, songs: List<PlayableMedia>): String =
        json.encodeToString(PortablePlaylist.serializer(), PortablePlaylist(name = name, songs = songs))

    /** The playlist in [text], or null when the file is not a Spotineil playlist file. */
    fun decodeJson(text: String): PortablePlaylist? = runCatching {
        json.decodeFromString(PortablePlaylist.serializer(), text.trim())
    }.getOrNull()
        ?.let { file -> file.copy(songs = file.songs.filter { it.mediaId.isNotBlank() && it.uri.isNotBlank() }) }
        ?.takeIf { it.songs.isNotEmpty() }

    /**
     * An M3U playlist. Every other player shows the songs from the `#EXTINF` lines; Spotineil also
     * writes its own `#EXTSPOTINEIL:` line so the exact song (id, stream link, cover) comes back.
     */
    fun encodeM3u(name: String, songs: List<PlayableMedia>): String = buildString {
        append("#EXTM3U\n")
        append("#PLAYLIST:" + clean(name) + "\n")
        songs.forEach { song ->
            val label = listOf(song.artist, song.title).filter { it.isNotBlank() }.joinToString(" - ")
            append("#EXTINF:" + (song.durationMs / 1000) + "," + clean(label) + "\n")
            val fields = listOf(song.mediaId, song.uri, song.artworkUrl.orEmpty(), song.durationMs.toString(), song.album.orEmpty())
            append("#EXTSPOTINEIL:" + fields.joinToString("|") { clean(it) } + "\n")
            append(song.webUrl() + "\n")
        }
    }

    /** The playlist in an M3U file, or null when it holds no song. */
    fun decodeM3u(text: String, fallbackName: String): PortablePlaylist? {
        var name = fallbackName
        val songs = mutableListOf<PlayableMedia>()
        var title = ""
        var artist = ""
        var durationMs = 0L
        var pending: PlayableMedia? = null

        fun reset() {
            title = ""
            artist = ""
            durationMs = 0L
        }

        /** Finishes the song being read; [url] is the plain link line, when there is one. */
        fun flush(url: String?) {
            // Only a link or a file path is a song. Any other line (a text file picked by mistake,
            // lyrics, notes) is skipped instead of becoming a "song" that can never play.
            val link = url?.takeIf { it.isNotBlank() && !it.startsWith("#") && looksLikeLink(it) }
            val media = pending
            when {
                media != null -> {
                    songs += if (link != null && media.uri.isBlank()) media.copy(uri = link) else media
                    pending = null
                    reset()
                }
                link != null -> {
                    val youtubeId = youtubeId(link)
                    if (youtubeId != null) {
                        // A plain M3U from another app: its YouTube link still plays here as a song.
                        songs += YouTubeVideo(
                            id = youtubeId,
                            title = if (artist.isNotBlank()) "$artist - $title" else title.ifBlank { youtubeId },
                            channel = artist,
                            thumbnailUrl = null,
                            durationMs = durationMs,
                        ).toPlayable()
                    } else {
                        songs += PlayableMedia(
                            mediaId = "m3u:" + link,
                            uri = link,
                            title = title.ifBlank { link.substringAfterLast('/').substringBefore('?').ifBlank { link } },
                            artist = artist,
                            durationMs = durationMs,
                        )
                    }
                    reset()
                }
            }
        }

        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#PLAYLIST:") -> name = line.removePrefix("#PLAYLIST:").trim().ifEmpty { name }
                line.startsWith("#EXTINF:") -> {
                    flush(null)
                    val meta = line.removePrefix("#EXTINF:")
                    durationMs = meta.substringBefore(',').trim().toLongOrNull()?.times(1000) ?: 0L
                    val label = meta.substringAfter(',', "").trim()
                    val split = label.indexOf(" - ")
                    if (split > 0) {
                        artist = label.take(split).trim()
                        title = label.drop(split + 3).trim()
                    } else {
                        title = label
                    }
                }
                line.startsWith("#EXTSPOTINEIL:") -> {
                    flush(null)
                    val f = line.removePrefix("#EXTSPOTINEIL:").split('|')
                    val mediaId = f.getOrNull(0).orEmpty().trim()
                    val uri = f.getOrNull(1).orEmpty().trim()
                    if (mediaId.isNotBlank() && uri.isNotBlank()) {
                        pending = PlayableMedia(
                            mediaId = mediaId,
                            uri = uri,
                            title = title.ifBlank { mediaId.substringAfterLast(':') },
                            artist = artist,
                            album = f.getOrNull(4)?.trim()?.takeIf { it.isNotBlank() },
                            artworkUrl = f.getOrNull(2)?.trim()?.takeIf { it.isNotBlank() },
                            durationMs = f.getOrNull(3)?.trim()?.toLongOrNull() ?: durationMs,
                        )
                    }
                }
                line.startsWith("#") -> Unit
                else -> flush(line)
            }
        }
        flush(null)
        val clean = songs.filter { it.mediaId.isNotBlank() && it.uri.isNotBlank() }.distinctBy { it.mediaId }
        return if (clean.isEmpty()) null else PortablePlaylist(name = name.ifBlank { fallbackName }, songs = clean)
    }

    private fun looksLikeLink(line: String): Boolean = "://" in line || line.startsWith("/")

    private val youtubeLink = Regex(
        "(?:youtu\\.be/|youtube\\.com/(?:watch\\?v=|shorts/|embed/))([A-Za-z0-9_-]{11})",
    )

    private fun youtubeId(url: String): String? = youtubeLink.find(url)?.groupValues?.getOrNull(1)

    /** A link any player can open: the YouTube Music page, or the audio stream itself. */
    fun PlayableMedia.webUrl(): String =
        if (isYouTube) "https://music.youtube.com/watch?v=" + mediaId.removePrefix(YOUTUBE_MEDIA_PREFIX) else uri

    private fun clean(s: String): String = s.replace('|', '/').replace('\n', ' ').replace('\r', ' ').trim()
}

/** One line of a text list: title and optional artist. */
data class TextListEntry(val title: String, val artist: String)

const val MAX_TEXT_LIST_LINES = 200

/**
 * Reads a plain text list of "Title - Artist" lines (also accept an en dash). Blank lines and
 * lines starting with # are skipped. Duplicates and empty titles are dropped, in line order,
 * up to [MAX_TEXT_LIST_LINES].
 */
fun parseTextList(text: String): List<TextListEntry> {
    val seen = HashSet<String>()
    val out = ArrayList<TextListEntry>()
    text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').lineSequence().forEach { raw ->
        if (out.size >= MAX_TEXT_LIST_LINES) return out
        val line = raw.removePrefix("\uFEFF").trim()
        if (line.isEmpty() || line.startsWith("#")) return@forEach
        val hyphen = line.indexOf(" - ").takeIf { it >= 0 } ?: Int.MAX_VALUE
        val ndash = line.indexOf(" \u2013 ").takeIf { it >= 0 } ?: Int.MAX_VALUE
        val split = minOf(hyphen, ndash)
        val title: String
        val artist: String
        if (split == Int.MAX_VALUE) {
            title = line
            artist = ""
        } else {
            title = line.take(split).trim()
            artist = line.drop(split + 3).trim()
        }
        if (title.isEmpty()) return@forEach
        val key = title.lowercase() + "\u0000" + artist.lowercase()
        if (!seen.add(key)) return@forEach
        out += TextListEntry(title, artist)
    }
    return out
}
