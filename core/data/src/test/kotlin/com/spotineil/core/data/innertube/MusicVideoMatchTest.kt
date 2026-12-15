package com.spotineil.core.data.innertube

import com.spotineil.core.model.VideoSize
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicVideoMatchTest {

    private fun time(text: String) = text.split(":").let { (m, s) -> (m.toLong() * 60 + s.toLong()) * 1000 }

    private fun video(id: String, title: String, artist: String, length: String, official: Boolean = true) =
        VideoCandidate(id, title, artist, time(length), official)

    private fun pick(candidates: List<VideoCandidate>, title: String, artist: String, length: String) =
        pickMusicVideo(candidates, title, artist, time(length))?.id

    // The real search results for these songs, in YouTube's order.
    private val lavenderHaze = listOf(
        video("h8DLofLM7No", "Lavender Haze", "Taylor Swift", "3:31"),
        video("mkR_Qwix4Ho", "Lavender Haze (Official Lyric Video)", "Taylor Swift", "3:27"),
        video("6pkXKQjCDu4", "Taylor Swift - Lavender Haze (Where Forever Feels Like Tonight)", "SwiftMelody", "5:29", official = false),
        video("70Uf4wVU0Vk", "Taylor Swift - Lavender Haze (Lyrics)", "LyricsZone", "3:25", official = false),
    )
    private val blindingLights = listOf(
        video("BwX8OS4cegU", "The Weeknd - Blinding Lights (Lyrics)", "7clouds Indie", "3:21", official = false),
        video("4NRXx6U8ABQ", "Blinding Lights (Official Video)", "The Weeknd", "4:23"),
        video("fHI8X4OXluQ", "Blinding Lights (Official Audio)", "The Weeknd", "3:24"),
        video("VJYpyC1SNPc", "Blinding Lights", "The Weeknd", "3:35"),
    )

    @Test
    fun `finds the official video and skips lyric, audio and fan videos`() {
        assertEquals("h8DLofLM7No", pick(lavenderHaze, "Lavender Haze", "Taylor Swift", "3:23"))
        assertEquals("4NRXx6U8ABQ", pick(blindingLights, "Blinding Lights", "The Weeknd", "3:22"))
        assertEquals("_ApV7Lm87cg", pick(listOf(video("_ApV7Lm87cg", "Off The Record", "IVE", "3:12")), "Off The Record", "IVE", "3:09"))
    }

    @Test
    fun `the order of the results doesn't put an unmarked video before the official one`() {
        assertEquals("4NRXx6U8ABQ", pick(blindingLights.reversed(), "Blinding Lights", "The Weeknd", "3:22"))
    }

    @Test
    fun `nothing is better than the wrong video`() {
        assertNull(pick(lavenderHaze.drop(1), "Lavender Haze", "Taylor Swift", "3:23"))
        // Another artist's song of the same name, another song, and a teaser.
        assertNull(pick(listOf(video("a", "Hello", "Lionel Richie", "5:27")), "Hello", "Adele", "4:55"))
        assertNull(pick(listOf(video("a", "Haze", "Taylor Swift", "3:20")), "Lavender Haze", "Taylor Swift", "3:23"))
        assertNull(pick(listOf(video("a", "Lavender Haze", "Taylor Swift", "0:30")), "Lavender Haze", "Taylor Swift", "3:23"))
    }

    @Test
    fun `a lyric or audio video is never the music video, even when the song is that`() {
        assertNull(
            pick(
                listOf(video("lyr", "Lavender Haze (Official Lyric Video)", "Taylor Swift", "3:27")),
                "Lavender Haze (Official Lyric Video)", "Taylor Swift", "3:23",
            ),
        )
        assertNull(
            pick(
                listOf(video("aud", "Blinding Lights (Official Audio)", "The Weeknd", "3:24")),
                "Blinding Lights (Official Audio)", "The Weeknd", "3:22",
            ),
        )
        // A real music video of a song that also has a lyric video still wins.
        assertEquals(
            "mv",
            pick(
                listOf(
                    video("lyr", "Song (Lyric Video)", "Artist", "3:20"),
                    video("mv", "Song (Official Music Video)", "Artist", "3:25"),
                ),
                "Song", "Artist", "3:20",
            ),
        )
    }

    @Test
    fun `other versions only match when the song is that version`() {
        val live = listOf(video("live", "Fix You (Live)", "Coldplay", "5:00"))
        assertNull(pick(live, "Fix You", "Coldplay", "4:55"))
        assertEquals("live", pick(live, "Fix You (Live)", "Coldplay", "4:55"))
        val rerecorded = listOf(video("tv", "Love Story (Taylor's Version)", "Taylor Swift", "3:56"))
        assertNull(pick(rerecorded, "Love Story", "Taylor Swift", "3:55"))
        assertEquals("tv", pick(rerecorded, "Love Story (Taylor’s Version)", "Taylor Swift", "3:55"))
    }

    @Test
    fun `names are compared without featured artists, accents or the artist in front`() {
        assertEquals("a", pick(listOf(video("a", "Beyoncé - Halo (Official Video) [4K]", "Beyoncé", "3:45")), "Halo", "Beyonce", "4:21"))
        assertEquals("b", pick(listOf(video("b", "Fortnight (feat. Post Malone) (Official Music Video)", "Taylor Swift", "4:05")), "Fortnight", "Taylor Swift, Post Malone", "3:49"))
        assertEquals("c", pick(listOf(video("c", "IVE 아이브 'Off The Record' MV", "IVE", "3:12")), "Off The Record", "IVE", "3:09"))
        assertEquals("d", pick(listOf(video("d", "밤편지", "IU", "4:30")), "밤편지", "IU", "4:13"))
    }

    @Test
    fun `reads videos from a search response`() {
        val json = """
            {"contents":[{"musicResponsiveListItemRenderer":{
              "playlistItemData":{"videoId":"4NRXx6U8ABQ"},
              "flexColumns":[
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Blinding Lights (Official Video)"}]}}},
                {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"The Weeknd"},{"text":" • "},{"text":"1B views"},{"text":" • "},{"text":"4:23"}]}}}
              ],
              "overlay":{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_OMV"}}
            }},{"musicResponsiveListItemRenderer":{"flexColumns":[]}}]}
        """
        assertEquals(
            listOf(VideoCandidate("4NRXx6U8ABQ", "Blinding Lights (Official Video)", "The Weeknd", 263_000, true)),
            videoCandidates(Json.parseToJsonElement(json)),
        )
    }

    @Test
    fun `sizes get the names people know`() {
        fun quality(w: Int, h: Int) = VideoSize(w, h, "video/webm", null).quality
        assertEquals(720, quality(1280, 720))
        assertEquals(1080, quality(1920, 1080))
        assertEquals(1080, quality(1920, 804)) // a wide film
        assertEquals(1080, quality(1080, 1920)) // upright
        assertEquals(1440, quality(2560, 1440))
        assertEquals(2160, quality(3840, 2160))
        assertEquals(2160, quality(3840, 1600))
    }
}
