package com.spotineil.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.spotineil.core.data.repository.LibraryRepository
import com.spotineil.core.data.repository.LocalMediaRepository
import com.spotineil.core.data.repository.PlaylistRepository
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.data.repository.SmartPlaylistRepository
import com.spotineil.core.data.repository.UserRepository
import com.spotineil.core.model.LibraryItem
import com.spotineil.core.model.LibraryItemType
import com.spotineil.core.model.LibrarySort
import com.spotineil.core.model.LocalTrack
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.SmartPlaylist
import com.spotineil.core.model.Track
import com.spotineil.core.model.UserSettings
import com.spotineil.core.player.PlayRequest
import com.spotineil.core.player.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val library: LibraryRepository,
    private val settings: SettingsRepository,
    private val playlists: PlaylistRepository,
    private val player: PlaybackController,
) : ViewModel() {

    private val _tab = MutableStateFlow(LibraryItemType.Playlist)
    val tab: StateFlow<LibraryItemType> = _tab.asStateFlow()

    val settingsState: StateFlow<UserSettings> =
        // Only while something shows it: this was Eagerly, which started a DataStore read on
        // every cold start even when the Library tab was never opened.
        settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserSettings())

    private val _likedCount = MutableStateFlow<Int?>(null)
    val likedCount: StateFlow<Int?> = _likedCount.asStateFlow()

    /** Emits the new playlist id after creation, for navigation. */
    private val _created = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val created: SharedFlow<String> = _created.asSharedFlow()

    private val _error = MutableSharedFlow<Throwable>(extraBufferCapacity = 1)
    val error: SharedFlow<Throwable> = _error.asSharedFlow()

    val items: Flow<PagingData<LibraryItem>> = combine(
        _tab,
        settings.settings.map { it.librarySort }.distinctUntilChanged(),
    ) { t, s -> t to s }
        .flatMapLatest { (t, s) -> library.items(t, s) }
        .cachedIn(viewModelScope)

    init {
        viewModelScope.launch { _likedCount.value = runCatching { library.likedSongsCount() }.getOrNull() }
    }

    fun selectTab(type: LibraryItemType) { _tab.value = type }
    fun setSort(sort: LibrarySort) = viewModelScope.launch { settings.setLibrarySort(sort) }
    fun setGrid(grid: Boolean) = viewModelScope.launch { settings.setLibraryGrid(grid) }

    fun createPlaylist(name: String, description: String?, public: Boolean, collaborative: Boolean) {
        viewModelScope.launch {
            runCatching { playlists.create(name.trim(), description?.trim()?.ifBlank { null }, public, collaborative) }
                .onSuccess { _created.tryEmit(it.id) }
                .onFailure { _error.tryEmit(it) }
        }
    }

    fun playShow(uri: String) = player.play(PlayRequest(contextUri = uri))
}

sealed interface SmartPlaylistUiState {
    data object Loading : SmartPlaylistUiState
    data class Loaded(val tracks: List<PlayableMedia>) : SmartPlaylistUiState
    data class Failed(val error: Throwable) : SmartPlaylistUiState
}

/** Smart playlists: lists worked out from the library and the play history, not stored anywhere. */
@HiltViewModel
class SmartPlaylistViewModel @Inject constructor(
    private val smartPlaylists: SmartPlaylistRepository,
    private val player: PlaybackController,
) : ViewModel() {

    val allPlaylists: List<SmartPlaylist> = smartPlaylists.allPlaylists

    private val _state = MutableStateFlow<SmartPlaylistUiState>(SmartPlaylistUiState.Loading)
    val state: StateFlow<SmartPlaylistUiState> = _state.asStateFlow()

    /** The media id of whatever is playing, so the list can mark the current row. */
    val nowPlayingMediaId: StateFlow<String?> = player.state.map { it.track?.media?.mediaId }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private var loaded: SmartPlaylist? = null

    fun load(playlist: SmartPlaylist, force: Boolean = false) {
        if (!force && loaded == playlist && _state.value is SmartPlaylistUiState.Loaded) return
        loaded = playlist
        _state.value = SmartPlaylistUiState.Loading
        viewModelScope.launch {
            _state.value = runCatching { smartPlaylists.getTracks(playlist) }
                .fold({ SmartPlaylistUiState.Loaded(it) }, { SmartPlaylistUiState.Failed(it) })
        }
    }

    fun play(tracks: List<PlayableMedia>, index: Int) {
        if (tracks.isNotEmpty()) player.playMedia(tracks, index.coerceIn(tracks.indices))
    }

    fun playAll(tracks: List<PlayableMedia>, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        player.playMedia(if (shuffle) tracks.shuffled() else tracks, 0)
    }
}

@HiltViewModel
class LikedSongsViewModel @Inject constructor(
    library: LibraryRepository,
    private val users: UserRepository,
    private val player: PlaybackController,
) : ViewModel() {
    val tracks: Flow<PagingData<Track>> = library.likedSongs().cachedIn(viewModelScope)
    val nowPlayingUri: StateFlow<String?> = player.state.map { it.track?.uri }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private suspend fun collectionUri(): String? =
        (users.cachedCurrentUser() ?: runCatching { users.refreshCurrentUser() }.getOrNull())
            ?.let { "spotify:user:${it.id}:collection" }

    fun play(index: Int, track: Track) = viewModelScope.launch {
        val ctx = collectionUri()
        player.play(if (ctx != null) PlayRequest(contextUri = ctx, index = index) else PlayRequest(uri = track.uri))
    }

    fun playAll(shuffle: Boolean) = viewModelScope.launch {
        collectionUri()?.let { player.play(PlayRequest(contextUri = it, shuffle = shuffle)) }
    }
}

sealed interface LocalFilesUiState {
    data object NeedsPermission : LocalFilesUiState
    data object Loading : LocalFilesUiState
    data class Loaded(val tracks: List<LocalTrack>, val videos: List<com.spotineil.core.model.SavedVideo> = emptyList()) : LocalFilesUiState
}

@HiltViewModel
class LocalFilesViewModel @Inject constructor(
    private val localMedia: LocalMediaRepository,
    private val player: PlaybackController,
    private val downloader: com.spotineil.core.player.youtube.YouTubeDownloader,
    private val settings: com.spotineil.core.data.repository.SettingsRepository,
    private val savedVideos: com.spotineil.core.player.youtube.SavedVideos,
) : ViewModel() {
    /** YouTube songs being downloaded (or saved / failed), for the Downloads page. */
    val downloads: StateFlow<List<com.spotineil.core.model.DownloadTask>> = downloader.tasks
    fun pauseDownload(id: String) = downloader.pause(id)
    fun resumeDownload(id: String) = downloader.resume(id)
    fun removeDownload(id: String) = downloader.remove(id)
    fun clearFinishedDownloads(filter: DownloadsFilter) = downloader.clearFinished(filter::shows)

    /** Takes [rows] off the download list and deletes [videos]; [onFailed] gets how many videos couldn't be. */
    fun deleteDownloads(
        rows: List<com.spotineil.core.model.DownloadTask>,
        videos: List<com.spotineil.core.model.SavedVideo>,
        onFailed: (Int) -> Unit,
    ) = viewModelScope.launch {
        rows.forEach { downloader.remove(it.id) }
        val failed = videos.count { !savedVideos.delete(it) }
        if (videos.isNotEmpty()) _state.value = load()
        if (failed > 0) onFailed(failed)
    }

    private val _state = MutableStateFlow<LocalFilesUiState>(LocalFilesUiState.NeedsPermission)
    val state: StateFlow<LocalFilesUiState> = _state.asStateFlow()

    /** True on the Downloads page: only songs Spotineil saved. */
    var downloadsOnly = false
        set(value) {
            if (field != value) {
                field = value
                _pagedVersion.value++
            }
        }

    /**
     * The Songs list, paged: MediaStore is asked for one window at a time instead of every
     * file on the phone. Restarts when permission arrives, the page kind changes, or [reload]
     * runs (after a delete). Albums/Artists grouping still needs every track, so that loads
     * separately on demand (see [groups]) rather than up front.
     */
    private val _pagedVersion = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val pagedTracks: Flow<PagingData<LocalTrack>> = _pagedVersion.flatMapLatest {
        if (downloadsOnly) localMedia.tracksPaging(downloadsOnly = true, folder = pickedFolder())
        else localMedia.tracksPaging(downloadsOnly = false, folder = null)
    }

    private val _groups = MutableStateFlow<List<LocalTrack>?>(null)

    /** Every local track, loaded only when the Albums/Artists tabs first ask for it. */
    val groups: StateFlow<List<LocalTrack>?> = _groups.asStateFlow()

    fun ensureGroups() {
        if (_groups.value != null) return
        viewModelScope.launch { _groups.value = runCatching { localMedia.tracks() }.getOrDefault(emptyList()) }
    }

    private suspend fun load(): LocalFilesUiState =
        if (downloadsOnly) LocalFilesUiState.Loaded(localMedia.downloads(pickedFolder()), savedVideos.list())
        else LocalFilesUiState.Loaded(emptyList()) // Songs come from pagedTracks; groups load on demand.

    /** The folder picked in Settings → Downloads → Save to, as the music library knows it ("Music/Mine/"). */
    private suspend fun pickedFolder(): String? =
        settings.settings.first().downloads.folderUri
            ?.let { com.spotineil.core.player.youtube.DownloadFolder.relativePath(android.net.Uri.parse(it)) }

    fun onPermissionResult(granted: Boolean) {
        if (!granted) { _state.value = LocalFilesUiState.NeedsPermission; return }
        _state.value = LocalFilesUiState.Loading
        _pagedVersion.value++
        viewModelScope.launch { _state.value = load() }
    }

    /** Reads the files again (after one was deleted). */
    fun reload() {
        _pagedVersion.value++
        // Refresh the groups if they were already loaded, instead of wiping them: the Albums/
        // Artists tabs only ask again when the tab changes, so a wiped cache would spin forever.
        if (_groups.value != null) {
            viewModelScope.launch { _groups.value = runCatching { localMedia.tracks() }.getOrDefault(emptyList()) }
        }
        viewModelScope.launch { _state.value = load() }
    }

    fun play(tracks: List<LocalTrack>, index: Int) {
        if (tracks.isNotEmpty()) player.playLocal(tracks, index)
    }
}
