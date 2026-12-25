package com.spotineil.feature.player

import androidx.paging.PagingData
import app.cash.turbine.test
import com.spotineil.core.data.repository.LibraryRepository
import com.spotineil.core.data.repository.UserRepository
import com.spotineil.core.model.LibraryItem
import com.spotineil.core.model.LibraryItemType
import com.spotineil.core.model.LibrarySort
import com.spotineil.core.model.PlaybackSource
import com.spotineil.core.model.PlaybackState
import com.spotineil.core.model.Product
import com.spotineil.core.model.Track
import com.spotineil.core.model.User
import com.spotineil.core.testing.FakePlaybackController
import com.spotineil.core.testing.MainDispatcherRule
import com.spotineil.core.testing.TestData
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private class FakeLibrary : LibraryRepository {
    val saved = mutableSetOf<String>()
    override fun items(type: LibraryItemType, sort: LibrarySort): Flow<PagingData<LibraryItem>> = emptyFlow()
    override fun likedSongs(): Flow<PagingData<Track>> = emptyFlow()
    override suspend fun likedSongsCount() = saved.size
    override suspend fun areTracksSaved(ids: List<String>) = ids.map { it in saved }
    override suspend fun setTrackSaved(id: String, saved: Boolean) { if (saved) this.saved += id else this.saved -= id }
    override suspend fun isAlbumSaved(id: String) = false
    override suspend fun setAlbumSaved(id: String, saved: Boolean) = Unit
    override suspend fun isFollowingArtist(id: String) = false
    override suspend fun setFollowingArtist(id: String, follow: Boolean) = Unit
    override suspend fun setFollowingPlaylist(id: String, follow: Boolean) = Unit
}

internal class FakeLikedMedia : com.spotineil.core.data.repository.LikedMediaRepository {
    private val items = kotlinx.coroutines.flow.MutableStateFlow<List<com.spotineil.core.model.PlayableMedia>>(emptyList())
    override val liked: kotlinx.coroutines.flow.Flow<List<com.spotineil.core.model.PlayableMedia>> = items
    override fun isLiked(mediaId: String) = items.map { list -> list.any { it.mediaId == mediaId } }
    override suspend fun setLiked(media: com.spotineil.core.model.PlayableMedia, liked: Boolean) {
        items.value = if (liked) items.value + media else items.value.filterNot { it.mediaId == media.mediaId }
    }
    val ids get() = items.value.map { it.mediaId }
}

/** No playlists unless a test adds them. */
internal class FakeUserPlaylists(
    private val lists: List<Pair<String, List<com.spotineil.core.model.PlayableMedia>>> = emptyList(),
) : com.spotineil.core.data.repository.UserPlaylistSource {
    override val playlists = kotlinx.coroutines.flow.flowOf(
        lists.map { (name, songs) ->
            com.spotineil.core.data.repository.UserPlaylist(
                id = name.lowercase(),
                name = name,
                songCount = songs.size,
                coverUrl = null,
                source = null,
            )
        },
    )
    override fun songs(id: String) = kotlinx.coroutines.flow.flowOf(
        lists.firstOrNull { it.first.lowercase() == id }?.second.orEmpty(),
    )
}

private class FakeUsers(product: Product) : UserRepository {
    override val currentUser = MutableStateFlow<User?>(User(id = "me", displayName = "Me", product = product))
    override suspend fun refreshCurrentUser() = currentUser.value!!
    override suspend fun cachedCurrentUser() = currentUser.value
    override suspend fun user(id: String) = currentUser.value!!
}

private class FakeCatalog : com.spotineil.core.data.innertube.InnerTubeCatalogRepository {
    override suspend fun search(query: String) = Result.success(com.spotineil.core.model.SearchResults())
    override suspend fun searchSongs(query: String) = Result.success(emptyList<com.spotineil.core.model.YouTubeVideo>())
    override suspend fun charts() = Result.success(emptyList<com.spotineil.core.model.YouTubeVideo>())
    override suspend fun resolveStream(
        videoId: String,
        quality: com.spotineil.core.model.AudioStreamQuality,
    ): Result<com.spotineil.core.data.innertube.ResolvedYouTubeStream> =
        Result.failure(UnsupportedOperationException("not used in tests"))
    override suspend fun findArtist(name: String) = Result.success(null)
    override suspend fun artist(channelId: String): Result<com.spotineil.core.data.innertube.YtArtistPage> =
        Result.failure(UnsupportedOperationException("not used in tests"))
    override suspend fun collectionSongs(browseId: String) = Result.success(emptyList<com.spotineil.core.model.YouTubeVideo>())
    override suspend fun moods() = Result.success(emptyList<com.spotineil.core.data.innertube.YtMood>())
    override suspend fun moodPlaylists(mood: com.spotineil.core.data.innertube.YtMood) =
        Result.success(emptyList<com.spotineil.core.model.Playlist>())
}

/** Settings that never change; the player tests do not exercise the settings flows. */
private class FakeSettingsRepository : com.spotineil.core.data.repository.SettingsRepository {
    override val settings = kotlinx.coroutines.flow.flowOf(com.spotineil.core.model.UserSettings())
    override suspend fun setThemeMode(mode: com.spotineil.core.model.ThemeMode) = Unit
    override suspend fun setBackground(uri: String?, isVideo: Boolean) = Unit
    override suspend fun setAccent(accent: com.spotineil.core.model.AccentColor) = Unit
    override suspend fun setTextSize(size: com.spotineil.core.model.TextSize) = Unit
    override suspend fun setFont(font: com.spotineil.core.model.AppFont) = Unit
    override suspend fun setTextColor(color: com.spotineil.core.model.TextColor) = Unit
    override suspend fun setDataSaver(enabled: Boolean) = Unit
    override suspend fun setReduceMotion(enabled: Boolean) = Unit
    override suspend fun setLanguage(language: com.spotineil.core.model.AppLanguage) = Unit
    override suspend fun setLanguageIfUnset(language: com.spotineil.core.model.AppLanguage) = false
    override suspend fun setLibrarySort(sort: com.spotineil.core.model.LibrarySort) = Unit
    override suspend fun setLibraryGrid(grid: Boolean) = Unit
    override suspend fun setGuestMode(enabled: Boolean) = Unit
    override suspend fun setTransition(mode: com.spotineil.core.model.TransitionMode) = Unit
    override suspend fun setAudio(audio: com.spotineil.core.model.AudioSettings) = Unit
    override suspend fun setDownloads(downloads: com.spotineil.core.model.DownloadSettings) = Unit
    override suspend fun setDownloadsWifiOnly(enabled: Boolean) = Unit
    override suspend fun setCoverStyle(style: com.spotineil.core.model.CoverStyle) = Unit
    override suspend fun setAnimatedArtwork(enabled: Boolean) = Unit
    override suspend fun setImmersiveCover(enabled: Boolean) = Unit
    override suspend fun setShowCoverAtTopOnScroll(enabled: Boolean) = Unit
    override suspend fun setUseSystemColors(enabled: Boolean) = Unit
    override suspend fun setVisualizerEnabled(enabled: Boolean) = Unit
    override suspend fun setVisualizerStyle(style: com.spotineil.core.model.VisualizerStyle) = Unit
    override suspend fun setLockScreenLyrics(enabled: Boolean) = Unit
    override suspend fun setCrashLogsEnabled(enabled: Boolean) = Unit
    override suspend fun setMiniPlayerDisplay(mode: com.spotineil.core.model.MiniPlayerDisplay) = Unit
    override suspend fun setGesture(slot: com.spotineil.core.model.GestureSlot, action: com.spotineil.core.model.GestureAction) = Unit
    override suspend fun setSkipIntro(enabled: Boolean) = Unit
    override suspend fun setSkipOutro(enabled: Boolean) = Unit
    override suspend fun setDefaultIntroSeconds(seconds: Int) = Unit
    override suspend fun setDefaultOutroSeconds(seconds: Int) = Unit
    override suspend fun setGoalsEnabled(enabled: Boolean) = Unit
    override suspend fun setDailyGoalMinutes(minutes: Int) = Unit
    override suspend fun setWeeklyGoalMinutes(minutes: Int) = Unit
    override suspend fun setGoalRemindersEnabled(enabled: Boolean) = Unit
    override suspend fun setGoalReminderTime(hour: Int, minute: Int) = Unit
    override suspend fun resetGoalStats() = Unit
    override suspend fun setLyricsAppearance(appearance: com.spotineil.core.model.LyricsAppearance) = Unit
    override suspend fun setPlayerButtons(layout: com.spotineil.core.model.PlayerButtonLayout) = Unit
    override suspend fun setPlaylistCleanup(settings: com.spotineil.core.model.PlaylistCleanupSettings) = Unit
    override suspend fun setCleanupLastScanAt(epochMs: Long) = Unit
    override suspend fun setFloatingPlayerPosition(x: Float?, y: Float?) = Unit
    override val eqPresets = kotlinx.coroutines.flow.flowOf(emptyList<com.spotineil.core.model.SavedEqPreset>())
    override suspend fun setEqPresets(presets: List<com.spotineil.core.model.SavedEqPreset>) = Unit
    override suspend fun setHearingCapPercent(percent: Int) = Unit
    override suspend fun setHearingWarningEnabled(enabled: Boolean) = Unit
    override suspend fun setAutoBackup(enabled: Boolean, uri: String?, intervalDays: Int) = Unit
    override suspend fun setAutoBackupLastAt(epochMs: Long) = Unit
}

class PlayerViewModelTest {

    @get:Rule val mainRule = MainDispatcherRule()

    private val player = FakePlaybackController().apply {
        state.value = PlaybackState(source = PlaybackSource.SpotifyAppRemote, track = TestData.nowPlaying, isPlaying = false, positionMs = 42_000)
    }

    @Test
    fun `like state is loaded for the current track and can be toggled`() = runTest {
        val library = FakeLibrary()
        val vm = PlayerViewModel(player, library, FakeLikedMedia(), FakeUsers(Product.Premium), { error("not used") }, com.spotineil.core.player.VoiceCommandRunner(player, FakeCatalog(), FakeLikedMedia(), FakeUserPlaylists()), FakeSettingsRepository(), com.spotineil.core.data.repository.FloatingWidgetsState())
        vm.uiState.test {
            var state = awaitItem()
            while (state.isLiked == null) state = awaitItem()
            assertFalse(state.isLiked!!)

            vm.toggleLike()
            while (state.isLiked != true) state = awaitItem()
            assertTrue("t1" in library.saved)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `free songs played on the device can be liked without an account`() = runTest {
        val media = com.spotineil.core.model.PlayableMedia(mediaId = "audius:42", uri = "https://s/42", title = "Free song", artist = "Artist", durationMs = 200_000)
        val local = FakePlaybackController().apply {
            state.value = PlaybackState(
                source = PlaybackSource.Local,
                track = TestData.nowPlaying.copy(uri = media.mediaId, media = media),
                isPlaying = true,
            )
        }
        val liked = FakeLikedMedia()
        val vm = PlayerViewModel(local, FakeLibrary(), liked, FakeUsers(Product.Free), { error("not used") }, com.spotineil.core.player.VoiceCommandRunner(local, FakeCatalog(), FakeLikedMedia(), FakeUserPlaylists()), FakeSettingsRepository(), com.spotineil.core.data.repository.FloatingWidgetsState())
        vm.uiState.test {
            var state = awaitItem()
            while (state.isLiked == null) state = awaitItem()
            assertTrue(state.canLike)
            assertFalse(state.isLiked!!)
            vm.toggleLike()
            while (state.isLiked != true) state = awaitItem()
            assertEquals(listOf("audius:42"), liked.ids)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `free accounts see the friendly notice`() = runTest {
        player.canPlayOnDemand.value = null
        val vm = PlayerViewModel(player, FakeLibrary(), FakeLikedMedia(), FakeUsers(Product.Free), { error("not used") }, com.spotineil.core.player.VoiceCommandRunner(player, FakeCatalog(), FakeLikedMedia(), FakeUserPlaylists()), FakeSettingsRepository(), com.spotineil.core.data.repository.FloatingWidgetsState())
        vm.uiState.test {
            var state = awaitItem()
            while (!state.showFreeNotice) state = awaitItem()
            assertTrue(state.showFreeNotice)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `controls are forwarded to the playback controller`() {
        val vm = PlayerViewModel(player, FakeLibrary(), FakeLikedMedia(), FakeUsers(Product.Premium), { error("not used") }, com.spotineil.core.player.VoiceCommandRunner(player, FakeCatalog(), FakeLikedMedia(), FakeUserPlaylists()), FakeSettingsRepository(), com.spotineil.core.data.repository.FloatingWidgetsState())
        vm.togglePlayPause(); vm.next(); vm.previous(); vm.seekTo(1234); vm.toggleShuffle(); vm.cycleRepeat()
        assertEquals(listOf("toggle", "next", "previous", "seek:1234", "shuffle", "repeat"), player.commands)
    }

    @Test
    fun `position is interpolated while playing and frozen while paused`() = runTest {
        var now = 10_000L
        val playing = PlaybackState(track = TestData.nowPlaying, isPlaying = true, positionMs = 1_000, positionTimestamp = 10_000)
        val ticks = positionFlow(playing, tickMs = 1) { now.also { now += 500 } }.take(3).toList()
        assertEquals(listOf(1_000L, 1_500L, 2_000L), ticks)

        val paused = playing.copy(isPlaying = false)
        assertEquals(listOf(1_000L), positionFlow(paused).toList())
    }
}
