package com.spotineil.core.ui

import com.spotineil.core.data.innertube.DirectVideo
import com.spotineil.core.data.innertube.ResolvedYouTubeVideo
import com.spotineil.core.model.VideoDownloadSettings
import com.spotineil.core.model.VideoFileFormat
import com.spotineil.core.model.VideoSize
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoFitTest {

    // The phone in the report: 946 px wide, with a cover of 776 px.
    private val screen = 946
    private val cover = 776

    @Test
    fun `a music video uses the whole width of the phone`() {
        assertEquals(946 to 532, videoFit(screen, cover, 16f / 9f))
    }

    @Test
    fun `a wide one without its black bars is as wide as the phone too`() {
        val (w, h) = videoFit(screen, cover, 2.25f)
        assertEquals(946, w)
        assertEquals(420, h)
        // In the report its picture was 776 x 345.
        assertTrue(w * h > 776 * 345 * 1.4)
    }

    @Test
    fun `upright and square videos never get taller than the cover`() {
        assertEquals(437 to 776, videoFit(screen, cover, 9f / 16f))
        assertEquals(776 to 776, videoFit(screen, cover, 1f))
    }

    @Test
    fun `on a tablet a wide screen doesn't push the buttons down`() {
        val (w, h) = videoFit(1600, 680, 16f / 9f)
        assertEquals(680, h)
        assertEquals(1209, w)
    }

    @Test
    fun `full screen shows the whole video, or fills the screen`() {
        // A 20:9 phone on its side.
        assertEquals(1920 to 1080, videoFit(2400, 1080, 16f / 9f))
        assertEquals(2400 to 1350, videoFit(2400, 1080, 16f / 9f, fill = true))
        assertEquals(2400 to 1067, videoFit(2400, 1080, 2.25f))
        assertEquals(2430 to 1080, videoFit(2400, 1080, 2.25f, fill = true))
        assertEquals(608 to 1080, videoFit(2400, 1080, 9f / 16f))
    }

    @Test
    fun `the best size that fits comes first, then smaller ones for when it isn't smooth`() {
        fun sizes(vararg q: Int) = q.map { VideoSize(it * 16 / 9, it, "video/webm", 1) }
        val all = sizes(144, 240, 360, 480, 720, 1080, 1440, 2160)
        assertEquals(listOf(1080, 720, 480, 360), watchSizes(all, 1080).map { it.quality })
        assertEquals(listOf(480, 360), watchSizes(all, 480).map { it.quality })
        // Nothing fits, or there are only tiny ones: the best that can be done.
        assertEquals(listOf(1440), watchSizes(sizes(1440, 2160), 1080).map { it.quality })
        assertEquals(listOf(240), watchSizes(sizes(144, 240), 1080).map { it.quality })
    }

    @Test
    fun `a direct file that fits plays first, then the stream sizes to step down to`() {
        fun stream(directHeight: Int?) = ResolvedYouTubeVideo(
            videoId = "v",
            durationMs = 200_000,
            sizes = listOf(
                VideoSize(1920, 1080, "video/webm", 1),
                VideoSize(1280, 720, "video/webm", 1),
                VideoSize(640, 360, "video/webm", 1),
            ),
            audioMimeType = "audio/webm",
            audioBytes = null,
            expiresAtEpochMillis = null,
            picture = { _, _ -> emptyFlow() },
            sound = { emptyFlow() },
            directVideo = directHeight?.let {
                DirectVideo("https://example.invalid/v", it * 16 / 9, it, "video/mp4", 1, emptyMap())
            },
        )
        // Direct 1080p replaces SABR 1080p at the front; duplicates are dropped.
        assertEquals(listOf(1080, 720, 360), playbackSizes(stream(1080), 1080).map { it.quality })
        // A smaller direct file leads within its own limit (Data saver).
        assertEquals(listOf(480, 360), playbackSizes(stream(480), 480).map { it.quality })
        // Over the limit, or no direct file at all: the watched sizes as before.
        assertEquals(listOf(1080, 720, 360), playbackSizes(stream(2160), 1080).map { it.quality })
        assertEquals(listOf(1080, 720, 360), playbackSizes(stream(null), 1080).map { it.quality })
    }

    private fun option(quality: Int, canConvert: Boolean = true) =
        VideoOption(VideoSize(quality * 16 / 9, quality, "video/webm", 1), canConvert)

    private fun ready(wanted: Int, vararg options: VideoOption) =
        VideoOptions.Ready("v", 1, 1, options.toList(), VideoDownloadSettings(quality = wanted))

    @Test
    fun `without asking, the size from Settings is used, or the closest smaller one`() {
        val all = arrayOf(option(720), option(1080), option(2160))
        assertEquals(1080, ready(1080, *all).usualOption.size.quality)
        assertEquals(1080, ready(1440, *all).usualOption.size.quality)
        assertEquals(2160, ready(2160, *all).usualOption.size.quality)
        // Only bigger ones: the smallest of them.
        assertEquals(1080, ready(720, option(1080), option(2160)).usualOption.size.quality)
    }

    @Test
    fun `a size the phone can't convert is saved as MKV`() {
        val big = option(2160, canConvert = false)
        assertEquals(VideoFileFormat.Mkv, big.formatFor(VideoFileFormat.Mp4))
        assertEquals(VideoFileFormat.Mkv, big.formatFor(VideoFileFormat.Mkv))
        assertEquals(VideoFileFormat.Avi, option(1080).formatFor(VideoFileFormat.Avi))
    }
}
