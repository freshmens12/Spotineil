package com.spotineil.core.player

import com.spotineil.core.model.NowPlayingTrack

/** Pure helpers for the "End of album" and "After N songs" sleep timer options. */

/** Album key: the trimmed lowercase album name, or the song itself (by uri) when it has no album. */
fun albumKey(album: String?, uri: String): String {
    val name = album?.trim()?.lowercase().orEmpty()
    return if (name.isNotEmpty()) name else "song:$uri"
}

fun albumKey(track: NowPlayingTrack?): String = if (track == null) "" else albumKey(track.album, track.uri)

/** True when there is no next song, or the next song's album is different from the current album. */
fun isLastOfAlbum(currentKey: String, nextAlbum: String?): Boolean {
    if (currentKey.isEmpty()) return false
    if (nextAlbum == null) return true
    return albumKey(nextAlbum, "") != currentKey
}

/** True when the song playing now is the last counted song (After N songs). */
fun isLastCountedSong(songsLeft: Int?): Boolean = songsLeft != null && songsLeft <= 1
