package com.spotineil.core.model

import kotlinx.serialization.Serializable

/** One song in the Downloads list: waiting, downloading, saved, or failed. */
@Serializable
data class DownloadTask(
    /** The YouTube video id (music videos: one of its own, see [video]). */
    val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String? = null,
    val status: DownloadStatus = DownloadStatus.Queued,
    /** Bytes of the stream received so far (kept when paused or offline, to continue from there). */
    val bytesDone: Long = 0,
    /** The stream's full size, once known. */
    val totalBytes: Long? = null,
    /** The saved file's name, once saved. */
    val fileName: String? = null,
    /** Where a saved music video is, to open or delete it. */
    val fileUri: String? = null,
    /** Direct address to fetch from (a podcast episode); null for YouTube songs. */
    val url: String? = null,
    val addedAt: Long = 0,
    /** The album or playlist folder it goes into (with the others of it), or null for a single song. */
    val folder: String? = null,
    /** Its place in that album or playlist (1, 2, …): the file name starts with it. */
    val track: Int? = null,
    /** The file type picked for this song, or null for the one in Settings. */
    val format: DownloadFormat? = null,
    /** Why it failed, when trying again wouldn't simply help. */
    val problem: DownloadProblem? = null,
    /** Set when this is a music video, not a song. */
    val video: VideoChoice? = null,
    /** How far converting is, 0..1, when known (not saved). */
    @kotlinx.serialization.Transient val converted: Float? = null,
    /** Current download speed while downloading (not saved). */
    @kotlinx.serialization.Transient val bytesPerSecond: Long = 0,
) {
    /** 0..1 while the size is known, else null. */
    val progress: Float?
        get() = when (status) {
            DownloadStatus.Done -> 1f
            DownloadStatus.Converting -> converted ?: 1f
            else -> totalBytes?.takeIf { it > 0 }?.let { (bytesDone.toFloat() / it).coerceIn(0f, 1f) }
        }

    val isActive: Boolean
        get() = status == DownloadStatus.Queued || status == DownloadStatus.Downloading ||
            status == DownloadStatus.Converting || status == DownloadStatus.WaitingForNetwork

    /** Active, and not just waiting for the internet. */
    val isWorking: Boolean get() = isActive && status != DownloadStatus.WaitingForNetwork

    /** Downloaded, but another video is being converted first (they take turns). */
    val isWaitingToConvert: Boolean
        get() = status == DownloadStatus.Converting && video?.format?.needsH264 == true && converted == null
}

/** Why a music video couldn't be saved. */
@Serializable
enum class DownloadProblem {
    /** There isn't enough free space on the phone. */
    NoSpace,
    /** It is too big for this kind of file (AVI). */
    TooBig,
    /** The phone couldn't make this kind of file. */
    NotConverted,
}

@Serializable
enum class DownloadStatus {
    /** Waiting for a free slot. */
    Queued,
    Downloading,
    /** The connection dropped: continues by itself when the internet is back. */
    WaitingForNetwork,
    /** Paused by you. */
    Paused,
    /** Downloaded; being turned into MP3/M4A and saved. */
    Converting,
    Done,
    Failed,
}

/** Summary of download storage usage on the device. */
data class DownloadStorageSummary(
    val totalBytes: Long = 0L,
    val songsCount: Int = 0,
    val videosCount: Int = 0,
    val folderBreakdown: Map<String, Long> = emptyMap(),
)
