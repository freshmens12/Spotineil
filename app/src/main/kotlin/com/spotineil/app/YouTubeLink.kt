package com.spotineil.app

import java.net.URI

/**
 * A YouTube or YouTube Music link the app was opened with (tapped in a browser, or shared to
 * Spotineil): a video and/or playlist to play, or a channel to open. Timestamp parameters are
 * ignored on purpose: songs always start from the beginning here.
 */
data class YouTubeLink(
    val videoId: String? = null,
    val playlistId: String? = null,
    val channelId: String? = null,
) {
    /** The browse id for [playlistId]: album lists ("MPRE…"/"OLAK…") already are browse ids. */
    val browseId: String? get() = playlistId?.let { id ->
        if (id.startsWith("VL") || id.startsWith("MPRE") || id.startsWith("OLAK")) id else "VL$id"
    }
}

/** Turns shared/opened text into a [YouTubeLink], or null when it is not a usable YouTube link. */
object YouTubeLinks {

    private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
    private val PLAYLIST_ID = Regex("[A-Za-z0-9_-]{8,}")
    private val CHANNEL_ID = Regex("UC[A-Za-z0-9_-]{20,}")
    private val URL_IN_TEXT = Regex("https?://\\S+")
    private val HOSTS = setOf("youtube.com", "music.youtube.com", "youtu.be", "youtube-nocookie.com")

    fun parse(raw: String?): YouTubeLink? {
        val text = extractUrl(raw ?: return null) ?: return null
        val uri = runCatching { URI(text) }.getOrNull() ?: return null
        val host = uri.host?.lowercase()?.removePrefix("www.")?.removePrefix("m.") ?: return null
        if (host !in HOSTS) return null

        val query = uri.query?.split('&')?.mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) null else part.substring(0, eq) to part.substring(eq + 1)
        }?.toMap().orEmpty()
        val segments = uri.path?.split('/')?.filter { it.isNotEmpty() }.orEmpty()

        fun video(id: String?): String? = id?.takeIf { VIDEO_ID.matches(it) }
        fun playlist(id: String?): String? = id?.takeIf { PLAYLIST_ID.matches(it) }

        // youtu.be/<id>
        if (host == "youtu.be") {
            val link = YouTubeLink(videoId = video(segments.firstOrNull()), playlistId = playlist(query["list"]))
            return link.takeIf { it.videoId != null || it.playlistId != null }
        }

        return when (segments.firstOrNull()) {
            "watch" -> YouTubeLink(video(query["v"]), playlist(query["list"]))
                .takeIf { it.videoId != null || it.playlistId != null }
            "playlist" -> YouTubeLink(playlistId = playlist(query["list"]))
                .takeIf { it.playlistId != null }
            "shorts", "live", "embed", "v" -> YouTubeLink(
                videoId = video(segments.getOrNull(1)),
                playlistId = playlist(query["list"]),
            ).takeIf { it.videoId != null || it.playlistId != null }
            "channel" -> YouTubeLink(channelId = segments.getOrNull(1)?.takeIf { CHANNEL_ID.matches(it) })
                .takeIf { it.channelId != null }
            else -> null
        }
    }

    /** The first web address in [text] (a shared message often has words around the link). */
    private fun extractUrl(text: String): String? =
        URL_IN_TEXT.find(text)?.value?.trimEnd('.', ',', ')', ']', '"', '\'')
}
