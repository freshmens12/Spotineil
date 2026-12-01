package com.spotineil.feature.library

import com.spotineil.core.model.DownloadStatus
import com.spotineil.core.model.DownloadTask
import com.spotineil.core.model.LocalTrack
import com.spotineil.core.model.SavedVideo

/** What the Downloads page shows. */
enum class DownloadsFilter {
    All, Music, Videos;

    fun shows(task: DownloadTask): Boolean = when (this) {
        All -> true
        Music -> task.video == null
        Videos -> task.video != null
    }
}

/** Everything the Downloads page shows with a [DownloadsFilter]: the download list, then the saved files. */
internal class DownloadsList(
    filter: DownloadsFilter,
    tasks: List<DownloadTask>,
    tracks: List<LocalTrack>,
    videos: List<SavedVideo>,
) {
    val tasks: List<DownloadTask> = tasks.filter(filter::shows)
    val tracks: List<LocalTrack> = if (filter == DownloadsFilter.Videos) emptyList() else tracks
    val videos: List<SavedVideo> = if (filter == DownloadsFilter.Music) emptyList() else videos

    val isEmpty: Boolean get() = tasks.isEmpty() && tracks.isEmpty() && videos.isEmpty()
}

/**
 * What is marked on the Downloads page: rows of the download list, and songs and videos saved on the
 * phone. Only ever holds things that are on the page now, so nothing hidden can be deleted.
 */
internal class MarkedDownloads(shown: DownloadsList, marked: Set<String>) {

    private val everything: Set<String> = buildSet {
        shown.tasks.forEach { add(key(it)) }
        shown.tracks.forEach { add(key(it)) }
        shown.videos.forEach { add(key(it)) }
    }

    val keys: Set<String> = marked intersect everything

    /** Songs whose files are deleted from the phone. */
    val songs: List<LocalTrack> = shown.tracks.filter { key(it) in keys }

    /** Music videos whose files are deleted from the phone. */
    val videos: List<SavedVideo> = shown.videos.filter { key(it) in keys }

    /** Rows of the download list: they only leave the list (unfinished ones are cancelled). */
    val rows: List<DownloadTask> = shown.tasks.filter { key(it) in keys }

    /** Files that will be gone for good. */
    val files: Int get() = songs.size + videos.size

    val allMarked: Boolean get() = everything.isNotEmpty() && keys.size == everything.size

    /** "Mark all", or none when everything already is. */
    fun markAllOrNone(): Set<String> = if (allMarked) emptySet() else everything

    fun toggled(key: String): Set<String> = if (key in keys) keys - key else keys + key

    companion object {
        fun key(task: DownloadTask) = "task:" + task.id
        fun key(track: LocalTrack) = "file:" + track.id
        fun key(video: SavedVideo) = "video:" + video.uri

        fun isSavedVideo(task: DownloadTask) = task.video != null && task.status == DownloadStatus.Done && task.fileUri != null
    }
}
