package com.spotineil.feature.library

import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.result.IntentSenderRequest
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import com.spotineil.core.designsystem.theme.dialogContainer
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.testTag
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.spotineil.core.designsystem.component.MediaCard
import com.spotineil.core.designsystem.component.MessageState
import com.spotineil.core.designsystem.component.TrackRow
import com.spotineil.core.designsystem.component.formatDuration
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.core.model.LocalTrack

/** A group of local tracks (an album or an artist). */
data class LocalGroup(val title: String, val subtitle: String, val artUri: String?, val tracks: List<LocalTrack>)

internal fun List<LocalTrack>.albums(): List<LocalGroup> =
    groupBy { it.album.ifBlank { "Unknown album" } to it.artist }
        .map { (key, tracks) -> LocalGroup(key.first, key.second, tracks.firstNotNullOfOrNull { it.albumArtUri }, tracks) }
        .sortedBy { it.title.lowercase() }

internal fun List<LocalTrack>.artists(): List<LocalGroup> =
    groupBy { it.artist }
        .map { (artist, tracks) -> LocalGroup(artist, "${tracks.size}", tracks.firstNotNullOfOrNull { it.albumArtUri }, tracks) }
        .sortedBy { it.title.lowercase() }

/**
 * Music files on this device: Songs / Albums / Artists. Synced lyrics come from LRCLIB in the
 * full player, just like for Spotify tracks. [onBack] is null when shown as a top-level tab.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalFilesRoute(onBack: (() -> Unit)?, downloadsOnly: Boolean = false, viewModel: LocalFilesViewModel = hiltViewModel()) {
    viewModel.downloadsOnly = downloadsOnly
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { viewModel.onPermissionResult(it) }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.onPermissionResult(true) else launcher.launch(permission)
    }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openGroup by remember { mutableStateOf<LocalGroup?>(null) }
    BackHandler(enabled = openGroup != null) { openGroup = null }

    val tracks = (state as? LocalFilesUiState.Loaded)?.tracks.orEmpty()
    // The Songs tab pages through MediaStore; Albums/Artists load every track only on demand.
    val pagedTracks = if (downloadsOnly) null else viewModel.pagedTracks.collectAsLazyPagingItems()
    val groupTracks by viewModel.groups.collectAsStateWithLifecycle()
    LaunchedEffect(tab) {
        if (tab > 0 && !downloadsOnly) viewModel.ensureGroups()
    }
    val downloadTasks by viewModel.downloads.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(DownloadsFilter.All) }
    val shown = DownloadsList(filter, downloadTasks, tracks, (state as? LocalFilesUiState.Loaded)?.videos.orEmpty())
    // A song finished saving: show it in the list below.
    val savedCount = downloadTasks.count { it.status == com.spotineil.core.model.DownloadStatus.Done }
    LaunchedEffect(savedCount) { if (downloadsOnly && state is LocalFilesUiState.Loaded) viewModel.reload() }

    // Deleting files the app does not own needs the user's OK; Android shows its own confirmation
    // (one for all of them on Android 11+, one for each file on Android 10).
    var toDelete by remember { mutableStateOf<LocalTrack?>(null) }
    var marked by remember { mutableStateOf<Set<String>?>(null) } // null = not choosing
    var deleteMarked by remember { mutableStateOf(false) }
    var waitingLegacy by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var afterDelete by remember { mutableStateOf<(() -> Unit)?>(null) }
    var askAndroid by remember { mutableStateOf<((android.content.IntentSender) -> Unit)?>(null) }

    fun finishDelete() {
        waitingLegacy = emptyList()
        openGroup = null
        viewModel.reload()
        afterDelete?.invoke()
        afterDelete = null
    }
    fun deleteLegacy(uris: List<Uri>) {
        uris.forEachIndexed { i, uri ->
            try {
                context.contentResolver.delete(uri, null, null)
            } catch (e: RecoverableSecurityException) {
                waitingLegacy = uris.drop(i)
                askAndroid?.invoke(e.userAction.actionIntent.intentSender)
                return
            } catch (_: SecurityException) {
                // No access to this file.
            }
        }
        finishDelete()
    }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val legacy = waitingLegacy
        when {
            result.resultCode != Activity.RESULT_OK -> {
                // Not allowed: the rest stays too. (On Android 10 some may already be gone.)
                waitingLegacy = emptyList()
                afterDelete = null
                viewModel.reload()
            }
            // Android 10 only gives access; the file is removed here. Android 11+ removes them itself.
            legacy.isNotEmpty() -> deleteLegacy(legacy)
            else -> finishDelete()
        }
    }
    askAndroid = { sender -> deleteLauncher.launch(IntentSenderRequest.Builder(sender).build()) }

    fun askDelete(track: LocalTrack) { toDelete = track }
    /** Deletes [songs] from the phone, then runs [then]. Nothing happens when Android's question is answered with no. */
    fun deleteConfirmed(songs: List<LocalTrack>, then: () -> Unit = {}) {
        val uris = songs.map { Uri.parse(it.contentUri) }
        afterDelete = then
        when {
            uris.isEmpty() -> finishDelete()
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                askAndroid?.invoke(MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender)
            else -> deleteLegacy(uris)
        }
    }
    fun deleteVideos(rows: List<com.spotineil.core.model.DownloadTask>, videos: List<com.spotineil.core.model.SavedVideo>) {
        viewModel.deleteDownloads(rows, videos) { failed ->
            android.widget.Toast.makeText(
                context,
                context.resources.getQuantityString(R.plurals.library_delete_marked_failed, failed, failed),
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
    }
    var videoToDelete by remember { mutableStateOf<com.spotineil.core.model.SavedVideo?>(null) }
    val choice = MarkedDownloads(shown, marked.orEmpty())
    BackHandler(enabled = marked != null) { marked = null }
    if (deleteMarked) {
        AlertDialog(
            containerColor = dialogContainer(),
            onDismissRequest = { deleteMarked = false },
            title = { Text(androidx.compose.ui.res.pluralStringResource(R.plurals.library_delete_marked_title, choice.keys.size, choice.keys.size)) },
            text = {
                Text(
                    listOfNotNull(
                        choice.files.takeIf { it > 0 }?.let { androidx.compose.ui.res.pluralStringResource(R.plurals.library_delete_marked_files, it, it) },
                        choice.rows.size.takeIf { it > 0 }?.let { androidx.compose.ui.res.pluralStringResource(R.plurals.library_delete_marked_rows, it, it) },
                    ).joinToString("\n\n"),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteMarked = false
                        val rows = choice.rows
                        val videos = choice.videos
                        deleteConfirmed(choice.songs) {
                            marked = null
                            deleteVideos(rows, videos)
                        }
                    },
                    modifier = Modifier.testTag("delete_marked_confirm"),
                ) { Text(stringResource(R.string.library_delete_marked), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteMarked = false }) { Text(stringResource(R.string.library_cancel)) } },
        )
    }
    videoToDelete?.let { video ->
        AlertDialog(
            containerColor = dialogContainer(),
            onDismissRequest = { videoToDelete = null },
            title = { Text(stringResource(R.string.library_delete_video_title)) },
            text = { Text(stringResource(R.string.library_delete_video_body, video.name)) },
            confirmButton = {
                TextButton(onClick = { videoToDelete = null; deleteVideos(emptyList(), listOf(video)) }) {
                    Text(stringResource(R.string.library_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { videoToDelete = null }) { Text(stringResource(R.string.library_cancel)) } },
        )
    }
    toDelete?.let { track ->
        AlertDialog(
            containerColor = dialogContainer(),
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.library_delete_title)) },
            text = { Text(stringResource(R.string.library_delete_body, track.title)) },
            confirmButton = {
                TextButton(onClick = { toDelete = null; deleteConfirmed(listOf(track)) }) {
                    Text(stringResource(R.string.library_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.library_cancel)) } },
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text(openGroup?.title ?: stringResource(if (downloadsOnly) R.string.library_downloads else R.string.library_local_files)) },
                navigationIcon = {
                    val back = if (openGroup != null) ({ openGroup = null }) else onBack
                    if (back != null) IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) }
                },
                actions = {
                    val list = openGroup?.tracks
                        ?: if (downloadsOnly) shown.tracks
                        else if (tab == 0) pagedTracks?.itemSnapshotList?.items?.filterNotNull().orEmpty()
                        else tracks
                    if (list.isNotEmpty()) {
                        IconButton(onClick = { viewModel.play(list.shuffled(), 0) }) { Icon(Icons.Rounded.Shuffle, stringResource(R.string.library_shuffle)) }
                        IconButton(onClick = { viewModel.play(list, 0) }) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.library_play)) }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            when (val s = state) {
                LocalFilesUiState.NeedsPermission -> MessageState(
                    Icons.Rounded.Lock,
                    stringResource(R.string.library_permission_title),
                    stringResource(R.string.library_permission_body),
                    actionLabel = stringResource(R.string.library_grant),
                    onAction = { launcher.launch(permission) },
                )
                LocalFilesUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                is LocalFilesUiState.Loaded -> when {
                    downloadsOnly && openGroup == null -> DownloadsPage(
                        filter = filter,
                        onFilter = { filter = it },
                        shown = shown,
                        nothing = downloadTasks.isEmpty() && s.tracks.isEmpty() && s.videos.isEmpty(),
                        viewModel = viewModel,
                        onDelete = ::askDelete,
                        onDeleteVideo = { videoToDelete = it },
                        choice = choice.takeIf { marked != null },
                        onMark = { marked = it },
                        onDeleteMarked = { deleteMarked = true },
                    )
                    openGroup != null -> SongList(openGroup!!.tracks, ::askDelete) { i -> viewModel.play(openGroup!!.tracks, i) }
                    else -> Column {
                        PrimaryTabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
                            listOf(R.string.library_songs, R.string.library_albums, R.string.library_artists).forEachIndexed { i, label ->
                                Tab(
                    selected = tab == i,
                    onClick = { tab = i },
                    text = { Text(stringResource(label)) },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                            }
                        }
                        when (tab) {
                            0 -> {
                                val paged = pagedTracks
                                if (paged == null) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                                } else if (paged.itemCount == 0 && paged.loadState.refresh !is LoadState.Loading) {
                                    MessageState(Icons.Rounded.FolderOff, stringResource(R.string.library_no_local), null)
                                } else {
                                    PagedSongList(paged, ::askDelete) { track ->
                                        val items = paged.itemSnapshotList.items.filterNotNull()
                                        viewModel.play(items, items.indexOfFirst { it.id == track.id }.coerceAtLeast(0))
                                    }
                                }
                            }
                            else -> {
                                val g = groupTracks
                                if (g == null) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                                } else if (g.isEmpty()) {
                                    MessageState(Icons.Rounded.FolderOff, stringResource(R.string.library_no_local), null)
                                } else if (tab == 1) {
                                    GroupGrid(remember(g) { g.albums() }, circle = false) { openGroup = it }
                                } else {
                                    GroupGrid(remember(g) { g.artists() }, circle = true) { openGroup = it }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SongList(tracks: List<LocalTrack>, onDelete: (LocalTrack) -> Unit, onPlay: (Int) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 16.dp)) {
        itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
            TrackRow(
                t.title, "${t.artist} • ${formatDuration(t.durationMs)}", onClick = { onPlay(i) }, imageUrl = t.albumArtUri,
                onMore = { onDelete(t) }, moreContentDescription = stringResource(R.string.library_delete),
            )
        }
    }
}

/** One window of the Songs tab at a time; tapping plays from the songs loaded so far. */
@Composable
private fun PagedSongList(paged: LazyPagingItems<LocalTrack>, onDelete: (LocalTrack) -> Unit, onPlay: (LocalTrack) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 16.dp)) {
        items(paged.itemCount, key = { paged.peek(it)?.id ?: it }) { i ->
            paged[i]?.let { t ->
                TrackRow(
                    t.title, "${t.artist} • ${formatDuration(t.durationMs)}", onClick = { onPlay(t) }, imageUrl = t.albumArtUri,
                    onMore = { onDelete(t) }, moreContentDescription = stringResource(R.string.library_delete),
                )
            }
        }
    }
}

@Composable
private fun GroupGrid(groups: List<LocalGroup>, circle: Boolean, onOpen: (LocalGroup) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = LocalBottomContentPadding.current + 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(groups, key = { it.title + "|" + it.subtitle }) { g ->
            MediaCard(
                title = g.title,
                subtitle = if (circle) stringResource(R.string.library_songs_count, g.tracks.size) else g.subtitle,
                imageUrl = g.artUri,
                onClick = { onOpen(g) },
                circle = circle,
            )
        }
    }
}

/**
 * Downloads: the songs and videos on their way (with progress and buttons), then the videos and
 * songs saved on the phone; all of them, or only music or videos. While choosing ([choice] isn't null), tapping marks things instead, to delete them together.
 */
@Composable
private fun DownloadsPage(
    filter: DownloadsFilter,
    onFilter: (DownloadsFilter) -> Unit,
    shown: DownloadsList,
    /** There is nothing at all, whatever the filter. */
    nothing: Boolean,
    viewModel: LocalFilesViewModel,
    onDelete: (LocalTrack) -> Unit,
    onDeleteVideo: (com.spotineil.core.model.SavedVideo) -> Unit,
    choice: MarkedDownloads?,
    onMark: (Set<String>?) -> Unit,
    onDeleteMarked: () -> Unit,
) {
    val context = LocalContext.current
    val tasks = shown.tasks
    val tracks = shown.tracks
    val videos = shown.videos
    if (nothing) {
        MessageState(Icons.Rounded.FolderOff, stringResource(R.string.library_no_downloads), null)
        return
    }
    Column(Modifier.fillMaxSize()) {
        // Above the list, so it stays in view however far you scroll.
        if (choice != null) {
            MarkBar(choice, onMark, onDeleteMarked)
        } else {
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                DownloadsFilterMenu(filter, onFilter)
                if (!shown.isEmpty) {
                    TextButton(onClick = { onMark(emptySet()) }, modifier = Modifier.testTag("downloads_select")) {
                        Text(stringResource(R.string.library_select))
                    }
                }
            }
        }
        if (shown.isEmpty) {
            MessageState(
                Icons.Rounded.FolderOff,
                stringResource(if (filter == DownloadsFilter.Videos) R.string.library_no_videos else R.string.library_no_music),
                null,
            )
            return
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 16.dp),
        ) {
            if (tasks.isNotEmpty()) {
                item(key = "tasksHeader") {
                    androidx.compose.foundation.layout.Row(
                        Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.library_download_list),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (choice == null && tasks.any { it.status == com.spotineil.core.model.DownloadStatus.Done }) {
                            TextButton(onClick = { viewModel.clearFinishedDownloads(filter) }) { Text(stringResource(R.string.library_download_clear)) }
                        }
                    }
                }
                items(tasks.size, key = { "task:" + tasks[it].id }) { i ->
                    val t = tasks[i]
                    val key = MarkedDownloads.key(t)
                    Markable(choice, key, onMark) {
                        DownloadTaskRow(
                            t,
                            onPause = { viewModel.pauseDownload(t.id) },
                            onResume = { viewModel.resumeDownload(t.id) },
                            onRemove = { viewModel.removeDownload(t.id) },
                            onOpen = { openVideo(context, t.fileUri.orEmpty(), t.video?.format) }.takeIf { MarkedDownloads.isSavedVideo(t) },
                            onLongClick = { onMark(setOf(key)) },
                            showButtons = choice == null,
                        )
                    }
                }
            }
            if (videos.isNotEmpty()) {
                item(key = "videosHeader") {
                    Text(
                        androidx.compose.ui.res.pluralStringResource(R.plurals.library_videos_size, videos.size, videos.size, android.text.format.Formatter.formatShortFileSize(context, videos.sumOf { it.sizeBytes })),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                items(videos.size, key = { MarkedDownloads.key(videos[it]) }) { i ->
                    val video = videos[i]
                    val key = MarkedDownloads.key(video)
                    Markable(choice, key, onMark) {
                        SavedVideoRow(
                            video,
                            onOpen = { openVideo(context, video.uri, video.format) },
                            onLongClick = { onMark(setOf(key)) },
                            onDelete = { onDeleteVideo(video) }.takeIf { choice == null },
                        )
                    }
                }
            }
            if (tracks.isNotEmpty()) {
                item(key = "savedHeader") {
                    Text(
                        androidx.compose.ui.res.pluralStringResource(R.plurals.library_downloads_size, tracks.size, tracks.size, android.text.format.Formatter.formatShortFileSize(context, tracks.sumOf { it.sizeBytes })),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                itemsIndexed(tracks, key = { _, t -> "file:" + t.id }) { i, t ->
                    val key = MarkedDownloads.key(t)
                    Markable(choice, key, onMark) {
                        TrackRow(
                            t.title, "${t.artist} • ${formatDuration(t.durationMs)}", onClick = { viewModel.play(tracks, i) }, imageUrl = t.albumArtUri,
                            onLongClick = { onMark(setOf(key)) },
                            onMore = { onDelete(t) }.takeIf { choice == null }, moreContentDescription = stringResource(R.string.library_delete),
                        )
                    }
                }
            }
        }
    }
}

/** "3 marked", Mark all (or Unmark all) and Delete. */
@Composable
internal fun MarkBar(choice: MarkedDownloads, onMark: (Set<String>?) -> Unit, onDelete: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { onMark(null) }, modifier = Modifier.testTag("mark_close")) {
            Icon(Icons.Rounded.Close, stringResource(R.string.library_cancel))
        }
        Text(
            androidx.compose.ui.res.pluralStringResource(R.plurals.library_marked, choice.keys.size, choice.keys.size),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = { onMark(choice.markAllOrNone()) }, modifier = Modifier.testTag("mark_all")) {
            Text(stringResource(if (choice.allMarked) R.string.library_unmark_all else R.string.library_mark_all))
        }
        TextButton(onClick = onDelete, enabled = choice.keys.isNotEmpty(), modifier = Modifier.testTag("delete_marked")) {
            Text(
                stringResource(R.string.library_delete_marked),
                color = if (choice.keys.isNotEmpty()) MaterialTheme.colorScheme.error else Color.Unspecified,
            )
        }
    }
}

/** A row with a checkbox while choosing: tapping anywhere on it marks or unmarks it. */
@Composable
private fun Markable(choice: MarkedDownloads?, key: String, onMark: (Set<String>?) -> Unit, row: @Composable () -> Unit) {
    if (choice == null) {
        row()
        return
    }
    Box {
        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(checked = key in choice.keys, onCheckedChange = null, modifier = Modifier.padding(start = 16.dp))
            Box(Modifier.weight(1f)) { row() }
        }
        // On top of the row, so its own taps (play, open) don't happen.
        Box(
            Modifier
                .matchParentSize()
                .toggleable(
                    value = key in choice.keys,
                    role = androidx.compose.ui.semantics.Role.Checkbox,
                    onValueChange = { onMark(choice.toggled(key)) },
                )
                .testTag("mark_$key"),
        )
    }
}

/** Opens a saved music video in the phone's video player. */
private fun openVideo(context: android.content.Context, uri: String, format: com.spotineil.core.model.VideoFileFormat?) {
    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
        .setDataAndType(Uri.parse(uri), format?.mimeType ?: "video/*")
        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (_: android.content.ActivityNotFoundException) {
        android.widget.Toast.makeText(context, R.string.library_video_no_player, android.widget.Toast.LENGTH_LONG).show()
    } catch (_: SecurityException) {
        android.widget.Toast.makeText(context, R.string.library_video_gone, android.widget.Toast.LENGTH_LONG).show()
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun DownloadTaskRow(
    task: com.spotineil.core.model.DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRemove: () -> Unit,
    /** Opens it (saved music videos). */
    onOpen: (() -> Unit)? = null,
    onLongClick: () -> Unit = {},
    showButtons: Boolean = true,
) {
    val status = task.status
    val percent = task.progress?.let { (it * 100).toInt() }
    val context = LocalContext.current
    fun size(bytes: Long) = android.text.format.Formatter.formatShortFileSize(context, bytes)
    // "45% • 3.1 MB of 6.9 MB • 1.2 MB/s"
    val details = listOfNotNull(
        percent?.let { "$it%" },
        task.totalBytes?.let { stringResource(R.string.library_download_size, size(task.bytesDone), size(it)) },
        task.bytesPerSecond.takeIf { it > 0 && status == com.spotineil.core.model.DownloadStatus.Downloading }?.let { stringResource(R.string.library_download_speed, size(it)) },
    ).joinToString(" • ")
    val text = when (status) {
        com.spotineil.core.model.DownloadStatus.Queued -> stringResource(R.string.library_download_queued)
        com.spotineil.core.model.DownloadStatus.Downloading ->
            if (details.isNotEmpty()) details else stringResource(R.string.library_download_starting)
        com.spotineil.core.model.DownloadStatus.WaitingForNetwork -> stringResource(R.string.library_download_offline, percent ?: 0)
        com.spotineil.core.model.DownloadStatus.Paused -> stringResource(R.string.library_download_paused, percent ?: 0)
        com.spotineil.core.model.DownloadStatus.Converting ->
            if (task.isWaitingToConvert) stringResource(R.string.library_download_convert_waiting)
            else if (task.video?.format?.needsH264 == true) stringResource(R.string.library_download_converting, percent ?: 0)
            else stringResource(R.string.library_download_saving)
        com.spotineil.core.model.DownloadStatus.Done -> stringResource(R.string.library_download_done, task.fileName.orEmpty())
        com.spotineil.core.model.DownloadStatus.Failed -> stringResource(
            when (task.problem) {
                com.spotineil.core.model.DownloadProblem.NoSpace -> R.string.library_download_no_space
                com.spotineil.core.model.DownloadProblem.TooBig -> R.string.library_download_too_big
                com.spotineil.core.model.DownloadProblem.NotConverted -> R.string.library_download_not_converted
                null -> R.string.library_download_failed
            },
        )
    }
    androidx.compose.foundation.layout.Row(
        Modifier
            .combinedClickable(onLongClick = onLongClick, onClick = { onOpen?.invoke() })
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)
            .testTag("download_task_${task.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.spotineil.core.designsystem.component.CoverImage(task.artworkUrl, null, Modifier.size(48.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(task.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            task.video?.let { video ->
                Text(
                    stringResource(R.string.library_download_video, video.size.quality, video.format.name.uppercase()),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
            }
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = when (status) {
                    com.spotineil.core.model.DownloadStatus.Failed -> MaterialTheme.colorScheme.error
                    com.spotineil.core.model.DownloadStatus.Done -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                // The reason has to be readable.
                maxLines = if (status == com.spotineil.core.model.DownloadStatus.Failed) 3 else 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            when (status) {
                com.spotineil.core.model.DownloadStatus.Downloading, com.spotineil.core.model.DownloadStatus.Paused, com.spotineil.core.model.DownloadStatus.WaitingForNetwork -> {
                    val p = task.progress
                    if (p != null) {
                        androidx.compose.material3.LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), drawStopIndicator = {})
                    } else {
                        androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                    }
                }
                com.spotineil.core.model.DownloadStatus.Converting -> {
                    val c = task.converted
                    if (c != null) {
                        androidx.compose.material3.LinearProgressIndicator(progress = { c }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), drawStopIndicator = {})
                    } else {
                        androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
                    }
                }
                else -> Unit
            }
        }
        if (showButtons) when (status) {
            com.spotineil.core.model.DownloadStatus.Queued, com.spotineil.core.model.DownloadStatus.Downloading, com.spotineil.core.model.DownloadStatus.WaitingForNetwork ->
                IconButton(onClick = onPause) { Icon(Icons.Rounded.Pause, stringResource(R.string.library_download_pause)) }
            com.spotineil.core.model.DownloadStatus.Paused ->
                IconButton(onClick = onResume) { Icon(Icons.Rounded.PlayArrow, stringResource(R.string.library_download_resume)) }
            com.spotineil.core.model.DownloadStatus.Failed ->
                IconButton(onClick = onResume) { Icon(Icons.Rounded.Refresh, stringResource(R.string.library_download_retry)) }
            else -> Unit
        }
        // Cancels at any point, also while a long song is being converted.
        if (showButtons) IconButton(onClick = onRemove) {
            Icon(
                Icons.Rounded.Close,
                stringResource(if (status == com.spotineil.core.model.DownloadStatus.Done) R.string.library_download_hide else R.string.library_download_cancel),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
