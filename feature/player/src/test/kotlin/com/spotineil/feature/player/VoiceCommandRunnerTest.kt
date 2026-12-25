package com.spotineil.feature.player

import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.data.innertube.ResolvedYouTubeStream
import com.spotineil.core.data.innertube.YtArtistPage
import com.spotineil.core.data.innertube.YtMood
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.PlaybackSource
import com.spotineil.core.model.PlaybackState
import com.spotineil.core.model.Playlist
import com.spotineil.core.model.SearchResults
import com.spotineil.core.model.YouTubeVideo
import com.spotineil.core.player.VoiceCommandRunner
import com.spotineil.core.player.VoiceResult
import com.spotineil.core.testing.FakePlaybackController
import com.spotineil.core.testing.TestData
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The library voice commands: shuffle liked songs, play a playlist, like / unlike this song. */
class VoiceCommandRunnerTest {

    private val songA = PlayableMedia(mediaId = "yt:a", uri = "ytmusic://a", title = "Song A", artist = "Artist", durationMs = 180_000)
    private val songB = PlayableMedia(mediaId = "yt:b", uri = "ytmusic://b", title = "Song B", artist = "Artist", durationMs = 190_000)
    private val songC = PlayableMedia(mediaId = "yt:c", uri = "ytmusic://c", title = "Song C", artist = "Artist", durationMs = 200_000)
    private val live = PlayableMedia(mediaId = "yt:live", uri = "ytmusic://live", title = "Live", artist = "Artist", isLive = true)

    private fun runner(
        player: FakePlaybackController,
        liked: FakeLikedMedia = FakeLikedMedia(),
        playlists: FakeUserPlaylists = FakeUserPlaylists(),
    ) = VoiceCommandRunner(player, FakeVoiceCatalog(), liked, playlists)

    private fun playerWithTrack(media: PlayableMedia?): FakePlaybackController = FakePlaybackController().apply {
        state.value = PlaybackState(
            source = PlaybackSource.Local,
            track = TestData.nowPlaying.copy(media = media),
            isPlaying = true,
        )
    }

    @Test
    fun `shuffle liked with no liked songs says so`() = runTest {
        val player = FakePlaybackController()
        assertEquals(VoiceResult.NoLikedSongs, runner(player).run("shuffle my liked songs"))
        assertTrue(player.mediaRequests.isEmpty())
    }

    @Test
    fun `shuffle liked plays every liked song shuffled`() = runTest {
        val player = FakePlaybackController()
        val liked = FakeLikedMedia().apply {
            setLiked(songA, true)
            setLiked(songB, true)
            setLiked(songC, true)
        }
        val result = runner(player, liked).run("shuffle my liked songs")
        assertEquals(VoiceResult.Shuffling(3), result)
        assertEquals(1, player.mediaRequests.size)
        assertEquals(setOf("yt:a", "yt:b", "yt:c"), player.mediaRequests.first().map { it.mediaId }.toSet())
        assertEquals(listOf("playMedia:0"), player.commands)
    }

    @Test
    fun `play playlist plays its songs in order`() = runTest {
        val player = FakePlaybackController()
        val playlists = FakeUserPlaylists(listOf("Road Trip" to listOf(songA, songB)))
        val result = runner(player, playlists = playlists).run("play my playlist road trip")
        assertEquals(VoiceResult.PlayingPlaylist("Road Trip"), result)
        assertEquals(listOf(songA, songB), player.mediaRequests.single())
        assertEquals(listOf("playMedia:0"), player.commands)
    }

    @Test
    fun `play playlist with an unknown name says it was not found`() = runTest {
        val player = FakePlaybackController()
        val playlists = FakeUserPlaylists(listOf("Road Trip" to listOf(songA)))
        val result = runner(player, playlists = playlists).run("play my playlist Party")
        assertEquals(VoiceResult.PlaylistNotFound("party"), result)
        assertTrue(player.mediaRequests.isEmpty())
    }

    @Test
    fun `play an empty playlist says it has no songs`() = runTest {
        val player = FakePlaybackController()
        val playlists = FakeUserPlaylists(listOf("Empty" to emptyList()))
        val result = runner(player, playlists = playlists).run("play my playlist Empty")
        assertEquals(VoiceResult.PlaylistEmpty("Empty"), result)
        assertTrue(player.mediaRequests.isEmpty())
    }

    @Test
    fun `like this song adds it to liked songs once`() = runTest {
        val player = playerWithTrack(songA)
        val liked = FakeLikedMedia()
        val voice = runner(player, liked)
        assertEquals(VoiceResult.Liked(TestData.nowPlaying.name), voice.run("like this song"))
        assertEquals(listOf("yt:a"), liked.ids)
        assertEquals(VoiceResult.AlreadyLiked(TestData.nowPlaying.name), voice.run("like this song"))
        assertEquals(listOf("yt:a"), liked.ids)
    }

    @Test
    fun `unlike this song removes it from liked songs`() = runTest {
        val player = playerWithTrack(songA)
        val liked = FakeLikedMedia()
        val voice = runner(player, liked)
        assertEquals(VoiceResult.AlreadyUnliked(TestData.nowPlaying.name), voice.run("unlike this song"))
        liked.setLiked(songA, true)
        assertEquals(VoiceResult.Unliked(TestData.nowPlaying.name), voice.run("unlike this song"))
        assertTrue(liked.ids.isEmpty())
    }

    @Test
    fun `nothing playing or a live stream cannot be liked`() = runTest {
        val idle = runner(FakePlaybackController())
        assertEquals(VoiceResult.CannotLike, idle.run("like this song"))

        val noMedia = runner(playerWithTrack(null))
        assertEquals(VoiceResult.CannotLike, noMedia.run("like this song"))

        val livePlayer = playerWithTrack(live)
        assertEquals(VoiceResult.CannotLike, runner(livePlayer).run("like this song"))
    }
}

/** Searching is not exercised here: every search returns no songs. */
private class FakeVoiceCatalog : InnerTubeCatalogRepository {
    override suspend fun search(query: String) = Result.success(SearchResults())
    override suspend fun searchSongs(query: String) = Result.success(emptyList<YouTubeVideo>())
    override suspend fun charts() = Result.success(emptyList<YouTubeVideo>())
    override suspend fun resolveStream(
        videoId: String,
        quality: com.spotineil.core.model.AudioStreamQuality,
    ): Result<ResolvedYouTubeStream> =
        Result.failure(UnsupportedOperationException("not used in tests"))
    override suspend fun findArtist(name: String) = Result.success(null)
    override suspend fun artist(channelId: String): Result<YtArtistPage> =
        Result.failure(UnsupportedOperationException("not used in tests"))
    override suspend fun collectionSongs(browseId: String) = Result.success(emptyList<YouTubeVideo>())
    override suspend fun moods() = Result.success(emptyList<YtMood>())
    override suspend fun moodPlaylists(mood: YtMood) = Result.success(emptyList<Playlist>())
}
