package com.spotineil.feature.library

import com.spotineil.core.model.DownloadStatus
import com.spotineil.core.model.DownloadTask
import com.spotineil.core.model.LocalTrack
import com.spotineil.core.model.SavedVideo
import com.spotineil.core.model.VideoChoice
import com.spotineil.core.model.VideoFileFormat
import com.spotineil.core.model.VideoSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What "Delete" would do can't be undone, so exactly what is marked must be deleted. */
class MarkedDownloadsTest {

    private val video = VideoChoice("v", VideoSize(1280, 720, "video/webm", 1), VideoFileFormat.Mp4, 1)

    private fun task(id: String, status: DownloadStatus, video: VideoChoice? = null, uri: String? = null) =
        DownloadTask(id = id, title = id, artist = "", status = status, video = video, fileUri = uri)

    private fun song(id: Long) = LocalTrack(id, "content://songs/$id", "Song $id", "", "", 1_000, null)

    private fun file(id: Int) = SavedVideo("content://videos/$id", "A - B (Music Video, 720p).mp4", 1, 0)

    private val savedSong = task("song", DownloadStatus.Done)
    private val loading = task("loading", DownloadStatus.Downloading)
    private val savedVideo = task("video", DownloadStatus.Done, video, "content://videos/1")
    private val loadingVideo = task("loadingVideo", DownloadStatus.Converting, video)
    private val tasks = listOf(savedSong, loading, savedVideo, loadingVideo)
    private val songs = listOf(song(1), song(2))
    private val videos = listOf(file(1), file(2))

    private fun shown(filter: DownloadsFilter = DownloadsFilter.All) = DownloadsList(filter, tasks, songs, videos)
    private fun marked(vararg keys: String) = MarkedDownloads(shown(), keys.toSet())

    @Test
    fun `nothing marked deletes nothing`() {
        val m = marked()
        assertEquals(0, m.files)
        assertTrue(m.rows.isEmpty())
        assertFalse(m.allMarked)
    }

    @Test
    fun `only what is marked is deleted`() {
        val m = marked("file:2", "video:content://videos/2", "task:song")
        assertEquals(listOf(song(2)), m.songs)
        assertEquals(listOf(file(2)), m.videos)
        assertEquals(listOf(savedSong), m.rows)
        assertEquals(2, m.files)
    }

    @Test
    fun `rows of the download list never delete a file`() {
        val m = marked(*tasks.map { MarkedDownloads.key(it) }.toTypedArray())
        assertEquals(tasks, m.rows)
        assertTrue(m.songs.isEmpty())
        assertTrue(m.videos.isEmpty())
        assertEquals(0, m.files)
    }

    @Test
    fun `mark all marks everything and again marks nothing`() {
        val all = MarkedDownloads(shown(), marked("file:1").markAllOrNone())
        assertTrue(all.allMarked)
        assertEquals(tasks.size + songs.size + videos.size, all.keys.size)
        assertEquals(songs, all.songs)
        assertEquals(videos, all.videos)
        assertEquals(tasks, all.rows)
        assertEquals(emptySet<String>(), all.markAllOrNone())
        val nothing = DownloadsList(DownloadsFilter.All, emptyList(), emptyList(), emptyList())
        assertTrue(nothing.isEmpty)
        assertFalse(MarkedDownloads(nothing, emptySet()).allMarked)
    }

    @Test
    fun `music shows only music, videos only videos`() {
        val music = shown(DownloadsFilter.Music)
        assertEquals(listOf(savedSong, loading), music.tasks)
        assertEquals(songs, music.tracks)
        assertTrue(music.videos.isEmpty())
        val video = shown(DownloadsFilter.Videos)
        assertEquals(listOf(savedVideo, loadingVideo), video.tasks)
        assertTrue(video.tracks.isEmpty())
        assertEquals(videos, video.videos)
    }

    @Test
    fun `mark all never touches what the filter hides`() {
        val inVideos = MarkedDownloads(shown(DownloadsFilter.Videos), emptySet())
        val all = MarkedDownloads(shown(DownloadsFilter.Videos), inVideos.markAllOrNone())
        assertTrue(all.allMarked)
        assertTrue(all.songs.isEmpty())
        assertEquals(videos, all.videos)
        assertEquals(listOf(savedVideo, loadingVideo), all.rows)
        // Marked before it was hidden: no longer counts.
        val everything = marked().markAllOrNone()
        assertTrue(MarkedDownloads(shown(DownloadsFilter.Music), everything).videos.isEmpty())
        assertTrue(MarkedDownloads(shown(DownloadsFilter.Videos), everything).songs.isEmpty())
    }

    @Test
    fun `things that are gone are no longer marked`() {
        val left = DownloadsList(DownloadsFilter.All, listOf(loading), listOf(song(1)), emptyList())
        val m = MarkedDownloads(left, setOf("task:video", "file:2", "file:1", "video:content://videos/1"))
        assertEquals(setOf("file:1"), m.keys)
        assertEquals(listOf(song(1)), m.songs)
        assertEquals(1, m.files)
        // Something new that arrives isn't marked by itself.
        assertFalse(MarkedDownloads(shown(), m.keys).allMarked)
    }

    @Test
    fun `tapping marks and unmarks`() {
        val m = marked("file:1")
        assertEquals(setOf("file:1", "task:video"), m.toggled("task:video"))
        assertEquals(emptySet<String>(), m.toggled("file:1"))
    }

    @Test
    fun `only names Spotineil gives count as its own videos`() {
        fun named(name: String) = SavedVideo("u", name, 1, 0)
        val own = named("Shanti Dope - City Girl (Music Video, 1080p).mp4")
        assertTrue(own.isOurs)
        assertEquals("Shanti Dope - City Girl", own.title)
        assertEquals(1080, own.quality)
        assertEquals(VideoFileFormat.Mp4, own.format)
        // A second copy gets a number, before or after the ending depending on the phone.
        assertTrue(named("A - B (Remix) (Music Video, 720p) (1).mkv").isOurs)
        assertEquals("A - B (Remix)", named("A - B (Remix) (Music Video, 720p) (1).mkv").title)
        assertEquals(VideoFileFormat.Avi, named("A (Music Video, 480p).AVI").format)
        // Someone's own recordings, in a folder they picked.
        listOf(
            "VID_20261201_095500.mp4", "Birthday (Music Video).mp4", "My song (Music Video, HD).mp4",
            "A - B (Music Video, 1080p).jpg", "(Music Video, 1080p).mp4", "A - B (Music Video, 1080p).mp4.part",
        ).forEach { assertFalse(it, named(it).isOurs) }
        assertNull(named("notes.txt").format)
        assertEquals("VID_1", named("VID_1.mp4").title)
    }
}
