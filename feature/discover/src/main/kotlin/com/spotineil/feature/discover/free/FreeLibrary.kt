package com.spotineil.feature.discover.free

import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Text
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Group
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.runtime.key
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.repository.LikedMediaRepository
import com.spotineil.core.data.repository.PodcastRepository
import com.spotineil.core.data.repository.RadioRepository
import com.spotineil.core.data.repository.RecentsRepository
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.component.MessageState
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.core.model.ArchiveCollection
import com.spotineil.core.model.Podcast
import com.spotineil.core.model.RadioStation
import com.spotineil.core.model.RecentItem
import com.spotineil.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn

data class FreeLibraryUiState(
    val likedCount: Int = 0,
    val podcasts: List<Podcast> = emptyList(),
    val stations: List<RadioStation> = emptyList(),
    /** Albums/concerts opened recently (there's no "save album" without an account). */
    val collections: List<ArchiveCollection> = emptyList(),
)

/** What the second pane on a tablet/wide screen can show (screens embeddable without route args). */
private sealed interface LibraryPane {
    data object Liked : LibraryPane
    data object History : LibraryPane
    data object Wrapped : LibraryPane
    data object ListeningMap : LibraryPane
}

enum class LibraryFilter(val label: Int) {
    All(R.string.free_filter_all),
    Podcasts(R.string.free_filter_podcasts),
    Stations(R.string.free_filter_stations),
    Albums(R.string.free_filter_albums),
}

@HiltViewModel
class FreeLibraryViewModel @Inject constructor(
    liked: LikedMediaRepository,
    podcasts: PodcastRepository,
    radio: RadioRepository,
    recents: RecentsRepository,
    private val freePlayer: FreePlayer,
    private val userPlaylists: com.spotineil.core.data.repository.UserPlaylistRepository,
    private val transfer: com.spotineil.core.data.repository.PlaylistTransferRepository,
    private val sharedPlaylists: com.spotineil.core.data.repository.SharedPlaylistRepository,
    party: com.spotineil.core.data.panel.PartyRepository,
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
) : ViewModel() {

    /** The Listen Party room this phone is in, if any (its code shows on the library row). */
    val partyRoom = party.room
    val state: StateFlow<FreeLibraryUiState> = combine(liked.liked, podcasts.followed, radio.favorites, recents.recent(50)) { l, p, s, r ->
        FreeLibraryUiState(l.size, p, s, r.filterIsInstance<RecentItem.Collection>().map { it.collection })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FreeLibraryUiState())

    fun playStation(station: RadioStation) = freePlayer.playStation(station)

    val playlists = userPlaylists.playlists.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val folders = userPlaylists.folders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<com.spotineil.core.data.repository.PlaylistFolder>())

    /** Makes a folder and hands its id to [then] (used by "Move to folder…" → "New folder"). */
    fun createFolder(name: String, then: (String) -> Unit = {}) = viewModelScope.launch { then(userPlaylists.createFolder(name)) }
    fun renameFolder(id: String, name: String) = viewModelScope.launch { userPlaylists.renameFolder(id, name) }
    fun deleteFolder(id: String) = viewModelScope.launch { userPlaylists.deleteFolder(id) }
    fun moveToFolder(playlistId: String, folderId: String?) = viewModelScope.launch { userPlaylists.moveToFolder(playlistId, folderId) }

    /** Makes an empty playlist and hands its id to [opened]. */
    fun createPlaylist(name: String, opened: (String) -> Unit) = viewModelScope.launch { opened(userPlaylists.create(name)) }

    private val _message = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 2)

    /** How an import went, for a short message at the bottom. */
    val message: kotlinx.coroutines.flow.SharedFlow<String> = _message.asSharedFlow()

    /** Joins a shared playlist by its code and opens the copy on this phone. */
    fun joinShared(code: String, opened: (String) -> Unit) = viewModelScope.launch {
        val id = sharedPlaylists.join(code)
        if (id == null) _message.tryEmit(context.getString(R.string.playlist_join_failed)) else opened(id)
    }

    /** Reads a playlist file (.json, .m3u or a Title - Artist text list) into a new playlist and opens it. */
    fun importPlaylist(uri: android.net.Uri, opened: (String) -> Unit) = viewModelScope.launch {
        runCatching { transfer.import(uri) }.fold(
            { result ->
                val text = if (result.missing > 0) {
                    context.getString(R.string.playlist_import_text_done, result.added, result.missing)
                } else {
                    context.getString(R.string.playlist_import_done, result.added, result.name)
                }
                _message.tryEmit(text)
                opened(result.playlistId)
            },
            { _message.tryEmit(context.getString(R.string.playlist_import_failed)) },
        )
    }
}

@Composable
fun FreeLibraryRoute(nav: FreeNavigation, viewModel: FreeLibraryViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    var naming by rememberSaveable { mutableStateOf(false) }
    // Playlist folders: "New folder" dialog, rename/delete targets, move target, and which folders are open.
    var newFolder by rememberSaveable { mutableStateOf(false) }
    var renameFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var movePlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var expandedFolders by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    if (naming) {
        com.spotineil.core.ui.PlaylistNameDialog(
            title = stringResource(R.string.free_create_playlist),
            initial = "",
            onDismiss = { naming = false },
            onConfirm = { name -> naming = false; viewModel.createPlaylist(name) { nav.onUserPlaylist(it) } },
        )
    }
    var joining by rememberSaveable { mutableStateOf(false) }
    if (joining) {
        JoinSharedDialog(onDismiss = { joining = false }, onJoin = { code -> viewModel.joinShared(code) { nav.onUserPlaylist(it) } })
    }
    val partyRoom by viewModel.partyRoom.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(LibraryFilter.All) }
    val show = { f: LibraryFilter -> filter == LibraryFilter.All || filter == f }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { viewModel.importPlaylist(it) { id -> nav.onUserPlaylist(id) } } }
    LaunchedEffect(Unit) { viewModel.message.collect { nav.onMessage(it) } }
    // On a tablet or an unfolded foldable, the rows that can be shown without navigation
    // arguments (Liked Songs, History, Wrapped, the listening map) fill the right pane
    // instead of opening a new screen; everything else still navigates as before.
    val twoPane = com.spotineil.core.ui.IsTwoPane()
    var pane by remember { mutableStateOf<LibraryPane?>(null) }
    val paneNav = nav.copy(onBack = { pane = null })

    val content: @Composable () -> Unit = {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 16.dp)) {
        item(key = "title") { ScreenTitle(stringResource(R.string.free_library_title), nav.onSettings, Modifier.statusBarsPadding()) }
        item(key = "filters") {
            FilterPills(LibraryFilter.entries, filter, { stringResource(it.label) }, { filter = it; pane = null }, Modifier.padding(bottom = 8.dp))
        }
        if (filter == LibraryFilter.All) {
            item(key = "liked") {
                LibraryRow(stringResource(R.string.free_liked_songs), pluralStringResource(R.plurals.free_liked_count, state.likedCount, state.likedCount), { if (twoPane) pane = LibraryPane.Liked else nav.onLikedSongs() }) { m ->
                    LikedArt(m)
                }
            }
            item(key = "history") {
                LibraryRow(stringResource(R.string.free_history), stringResource(R.string.free_history_desc), { if (twoPane) pane = LibraryPane.History else nav.onHistory() }) { m -> HistoryArt(m) }
            }
            item(key = "onThisDay") {
                LibraryRow(stringResource(R.string.on_this_day_title), stringResource(R.string.on_this_day_desc), nav.onOnThisDay) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "lyricsSearch") {
                LibraryRow(stringResource(R.string.lyrics_search_title), stringResource(R.string.lyrics_search_desc), nav.onLyricsSearch) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "downloads") {
                LibraryRow(stringResource(R.string.free_downloads), stringResource(R.string.free_downloads_desc), nav.onDownloads) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.DownloadDone, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "listeningMap") {
                LibraryRow(stringResource(R.string.map_title), stringResource(R.string.map_row_desc), { if (twoPane) pane = LibraryPane.ListeningMap else nav.onListeningMap() }) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.CalendarMonth, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "wrapped") {
                LibraryRow(stringResource(R.string.wrapped_title), stringResource(R.string.wrapped_row_desc), { if (twoPane) pane = LibraryPane.Wrapped else nav.onWrapped() }) { m ->
                    Box(m.background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(androidx.compose.ui.graphics.Color(0xFF450AF5), androidx.compose.ui.graphics.Color(0xFFE8115B)))), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "listenParty") {
                LibraryRow(
                    stringResource(R.string.free_listen_party),
                    if (partyRoom != null) stringResource(R.string.party_row_room, partyRoom!!.code) else stringResource(R.string.free_listen_party_desc),
                    nav.onParty,
                ) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Groups, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "spotify") {
                LibraryRow(stringResource(R.string.spotify_title), stringResource(R.string.spotify_row_desc), nav.onSpotify) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.LibraryMusic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "device") {
                LibraryRow(stringResource(R.string.free_on_device), stringResource(R.string.free_on_device_desc), nav.onLocalMusic) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PhoneAndroid, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "smartPlaylists") {
                LibraryRow(stringResource(R.string.smart_playlists_title), stringResource(R.string.smart_playlists_desc), nav.onSmartPlaylists) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "followedArtists") {
                LibraryRow(stringResource(R.string.followed_artists_title), stringResource(R.string.followed_artists_row_desc), nav.onFollowedArtists) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Person, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "playlistsH") {
                Text(
                    stringResource(R.string.free_your_playlists),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }
            item(key = "createPlaylist") {
                LibraryRow(stringResource(R.string.free_create_playlist), stringResource(R.string.free_create_playlist_desc), { naming = true }) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "newFolder") {
                LibraryRow(stringResource(R.string.folder_new), stringResource(R.string.folder_new_desc), { newFolder = true }) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.CreateNewFolder, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "importPlaylist") {
                LibraryRow(
                    stringResource(R.string.playlist_import),
                    stringResource(R.string.playlist_import_desc),
                    {
                        importLauncher.launch(
                            arrayOf("application/json", "audio/x-mpegurl", "text/plain", "application/octet-stream"),
                        )
                    },
                ) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.PlaylistAdd, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "joinShared") {
                LibraryRow(stringResource(R.string.playlist_join), stringResource(R.string.playlist_join_desc), { joining = true }) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Group, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    }
                }
            }
            // Folders first: each folder row opens or closes its playlists inline.
            items(folders, key = { "folder:" + it.id }) { folder ->
                val inside = playlists.filter { it.folderId == folder.id }
                val open = folder.id in expandedFolders
                Column {
                    FolderRow(
                        name = folder.name,
                        count = inside.size,
                        expanded = open,
                        onToggle = {
                            expandedFolders = ArrayList(expandedFolders).also { set ->
                                if (open) set.remove(folder.id) else set.add(folder.id)
                            }
                        },
                        onRename = { renameFolderId = folder.id },
                        onDelete = { deleteFolderId = folder.id },
                    )
                    if (open) {
                        inside.forEach { p ->
                            key(p.id) {
                                FreePlaylistRow(
                                    playlist = p,
                                    onOpen = { nav.onUserPlaylist(p.id) },
                                    onMove = { movePlaylistId = p.id },
                                )
                            }
                        }
                    }
                }
            }
            // Playlists with no folder stay in the main list as before.
            items(playlists.filter { it.folderId == null }, key = { "up:" + it.id }) { p ->
                FreePlaylistRow(
                    playlist = p,
                    onOpen = { nav.onUserPlaylist(p.id) },
                    onMove = { movePlaylistId = p.id },
                )
            }
        }
        if (show(LibraryFilter.Podcasts)) {
            items(state.podcasts, key = { "p:" + it.feedUrl }) { p ->
                LibraryRow(p.title, stringResource(R.string.free_type_podcast, p.author), { nav.onPodcast(p) }) { m ->
                    CoverImage(p.artworkUrl, null, m, placeholderIcon = Icons.Rounded.Podcasts)
                }
            }
        }
        if (show(LibraryFilter.Stations)) {
            items(state.stations, key = { "s:" + it.id }) { s ->
                LibraryRow(s.name, stringResource(R.string.free_type_station, s.subtitle), { viewModel.playStation(s) }, circle = true) { m ->
                    CoverImage(s.faviconUrl, null, m, placeholderIcon = Icons.Rounded.Radio)
                }
            }
        }
        if (show(LibraryFilter.Albums)) {
            items(state.collections, key = { "c:" + it.id }) { c -> CollectionRow(c) { nav.onCollection(c) } }
        }
        val nothing = when (filter) {
            LibraryFilter.All -> false
            LibraryFilter.Podcasts -> state.podcasts.isEmpty()
            LibraryFilter.Stations -> state.stations.isEmpty()
            LibraryFilter.Albums -> state.collections.isEmpty()
        }
        if (nothing || (filter == LibraryFilter.All && state.podcasts.isEmpty() && state.stations.isEmpty() && state.collections.isEmpty() && state.likedCount == 0)) {
            item(key = "empty") { MessageState(Icons.Rounded.LibraryMusic, stringResource(R.string.free_library_empty), null) }
        }
    }
    }

    if (newFolder) {
        com.spotineil.core.ui.PlaylistNameDialog(
            title = stringResource(R.string.folder_new),
            initial = "",
            onDismiss = { newFolder = false },
            onConfirm = { name -> newFolder = false; viewModel.createFolder(name) },
        )
    }
    renameFolderId?.let { id ->
        val folder = folders.firstOrNull { it.id == id }
        if (folder != null) {
            com.spotineil.core.ui.PlaylistNameDialog(
                title = stringResource(R.string.folder_rename),
                initial = folder.name,
                onDismiss = { renameFolderId = null },
                onConfirm = { name -> renameFolderId = null; viewModel.renameFolder(id, name) },
            )
        }
    }
    deleteFolderId?.let { id ->
        val folder = folders.firstOrNull { it.id == id }
        if (folder != null) {
            AlertDialog(
                containerColor = com.spotineil.core.designsystem.theme.dialogContainer(),
                onDismissRequest = { deleteFolderId = null },
                title = { Text(stringResource(R.string.folder_delete_title)) },
                text = { Text(stringResource(R.string.folder_delete_body, folder.name)) },
                confirmButton = {
                    TextButton(onClick = { deleteFolderId = null; viewModel.deleteFolder(id) }) {
                        Text(stringResource(R.string.folder_delete), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(onClick = { deleteFolderId = null }) { Text(stringResource(R.string.cancel)) } },
            )
        }
    }
    movePlaylistId?.let { id ->
        MoveToFolderDialog(
            folders = folders,
            onDismiss = { movePlaylistId = null },
            onSelect = { folderId -> movePlaylistId = null; viewModel.moveToFolder(id, folderId) },
            onNewFolder = { name ->
                viewModel.createFolder(name) { newId ->
                    viewModel.moveToFolder(id, newId)
                    movePlaylistId = null
                }
            },
        )
    }

    if (twoPane) {
        com.spotineil.core.ui.AdaptivePaneLayout(
            listPane = content,
            detailPane = {
                when (pane) {
                    LibraryPane.Liked -> LikedMediaScreen(paneNav)
                    LibraryPane.History -> HistoryScreen(paneNav)
                    LibraryPane.Wrapped -> WrappedScreen(paneNav)
                    LibraryPane.ListeningMap -> com.spotineil.feature.discover.free.wrapped.ListeningMapScreen(paneNav)
                    null -> MessageState(
                        Icons.Rounded.LibraryMusic,
                        stringResource(R.string.free_library_pick_something),
                        null,
                    )
                }
            },
        )
    } else {
        content()
    }
}

/** Asks for the short code of a shared playlist. */
@Composable
private fun JoinSharedDialog(onDismiss: () -> Unit, onJoin: (String) -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        containerColor = com.spotineil.core.designsystem.theme.dialogContainer(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.playlist_join)) },
        text = {
            Column {
                Text(stringResource(R.string.playlist_join_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(8) },
                    label = { Text(stringResource(R.string.playlist_join_hint)) },
                    singleLine = true,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onJoin(code); onDismiss() }, enabled = code.length >= 4) {
                Text(stringResource(R.string.playlist_join_action))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.playlist_cancel)) } },
    )
}

/** One folder row: tap to open or close it inline, ⋮ to rename or delete it. */
@Composable
private fun FolderRow(name: String, count: Int, expanded: Boolean, onToggle: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(64.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (expanded) Icons.Rounded.FolderOpen else Icons.Rounded.Folder,
                null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(pluralStringResource(R.plurals.folder_playlist_count, count, count), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Rounded.MoreVert, stringResource(R.string.folder_options))
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = com.spotineil.core.designsystem.theme.menuContainer()) {
                DropdownMenuItem(text = { Text(stringResource(R.string.folder_rename)) }, onClick = { menu = false; onRename() })
                DropdownMenuItem(text = { Text(stringResource(R.string.folder_delete)) }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

/** One playlist row in Your Library: cover (own picture, else first song's art), name, songs, ⋮ move. */
@Composable
private fun FreePlaylistRow(playlist: com.spotineil.core.data.repository.UserPlaylist, onOpen: () -> Unit, onMove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(
            com.spotineil.core.data.repository.playlistCoverModel(playlist),
            null,
            Modifier.size(64.dp),
            shape = RoundedCornerShape(4.dp),
            placeholderIcon = Icons.AutoMirrored.Rounded.QueueMusic,
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(playlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(R.plurals.playlist_song_count, playlist.songCount, playlist.songCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Rounded.MoreVert, stringResource(R.string.playlist_options))
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = com.spotineil.core.designsystem.theme.menuContainer()) {
                DropdownMenuItem(text = { Text(stringResource(R.string.folder_move)) }, onClick = { menu = false; onMove() })
            }
        }
    }
}

/** "Move to folder…": No folder, every folder, and a New folder field. */
@Composable
private fun MoveToFolderDialog(
    folders: List<com.spotineil.core.data.repository.PlaylistFolder>,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
    onNewFolder: (String) -> Unit,
) {
    var makingNew by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        containerColor = com.spotineil.core.designsystem.theme.dialogContainer(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.folder_move)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                MoveRow(stringResource(R.string.folder_none)) { onSelect(null) }
                folders.forEach { folder -> MoveRow(folder.name) { onSelect(folder.id) } }
                if (makingNew) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.folder_new)) },
                        singleLine = true,
                    )
                    TextButton(onClick = { onNewFolder(name) }, enabled = name.isNotBlank()) {
                        Text(stringResource(R.string.save))
                    }
                } else {
                    MoveRow(stringResource(R.string.folder_new)) { makingNew = true }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun MoveRow(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
    )
}

/** Listen Party moved to its own screen (see free/party/PartyScreen.kt). */
