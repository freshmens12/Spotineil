package com.spotineil.core.model

/**
 * A playlist (or Liked Songs) set to keep itself downloaded: anything added to it is saved to the
 * phone without being asked for.
 */
data class AutoDownloadRule(
    val id: String,
    val name: String,
    val isLikedSongs: Boolean,
    val enabled: Boolean = true,
    val lastSyncMs: Long = 0,
    /** null means the file type picked in Settings - Downloads. */
    val format: DownloadFormat? = null,
)

/** What a rule watches. */
sealed interface AutoDownloadSource {
    val id: String
    val typeName: String

    data object LikedSongs : AutoDownloadSource {
        override val id = LIKED_ID
        override val typeName = LIKED_TYPE
    }

    data class Playlist(val playlistId: String) : AutoDownloadSource {
        override val id get() = playlistId
        override val typeName get() = PLAYLIST_TYPE
    }

    companion object {
        const val LIKED_ID = "liked_songs"
        const val LIKED_TYPE = "LikedSongs"
        const val PLAYLIST_TYPE = "Playlist"
    }
}
