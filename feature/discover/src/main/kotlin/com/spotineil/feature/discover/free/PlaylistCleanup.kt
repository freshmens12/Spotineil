package com.spotineil.feature.discover.free

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.db.UserPlaylistItemEntity
import com.spotineil.core.data.innertube.InnerTubeCatalogRepository
import com.spotineil.core.data.repository.PlayLogRepository
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.data.repository.UserPlaylistRepository
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.component.MessageState
import com.spotineil.core.designsystem.theme.sheetContainer
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.youtubeVideoId
import com.spotineil.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Why a playlist entry is a cleanup candidate. */
enum class CleanupReason { Duplicate, Unavailable, Inactive }

/** One playlist entry the scan found, with its index in the playlist. */
data class CleanupCandidate(
    val index: Int,
    val media: PlayableMedia,
    val reason: CleanupReason,
    /** For duplicates: this is the first occurrence (kept unless the listener says otherwise). */
    val firstOccurrence: Boolean = false,
)

data class PlaylistCleanupUiState(
    val scanning: Boolean = false,
    val scanDone: Int = 0,
    val scanTotal: Int = 0,
    val candidates: List<CleanupCandidate> = emptyList(),
    /** Indices ticked for removal. Duplicates default to everything but the first copy. */
    val selected: Set<Int> = emptySet(),
    /** How many entries the applied cleanup removed, or null while nothing was applied. */
    val appliedCount: Int? = null,
    val failed: Boolean = false,
)

/**
 * Scans one of this phone's playlists for duplicates, unavailable songs and long-unplayed
 * songs, then removes only what the listener ticked (with an undo snapshot kept). Nothing is
 * deleted by the scan itself unless duplicates auto-apply was explicitly turned on; network
 * failures count as "unknown", never as unavailable.
 */
@HiltViewModel
class PlaylistCleanupViewModel @Inject constructor(
    private val playlists: UserPlaylistRepository,
    private val playLog: PlayLogRepository,
    private val catalog: InnerTubeCatalogRepository,
    private val settingsRepo: SettingsRepository,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(PlaylistCleanupUiState())
    val state: StateFlow<PlaylistCleanupUiState> = _state.asStateFlow()

    private var scanJob: Job? = null
    private var playlistId: String? = null
    private var undoSnapshot: List<UserPlaylistItemEntity>? = null

    fun start(playlistId: String) {
        if (scanJob?.isActive == true && this.playlistId == playlistId) return
        this.playlistId = playlistId
        undoSnapshot = null
        _state.value = PlaylistCleanupUiState(scanning = true)
        scanJob = viewModelScope.launch {
            val result = runCatching { scan(playlistId) }
            _state.value = result.getOrElse {
                PlaylistCleanupUiState(failed = true)
            }
            if (result.isSuccess) settingsRepo.setCleanupLastScanAt(System.currentTimeMillis())
        }
    }

    private suspend fun scan(playlistId: String): PlaylistCleanupUiState {
        val cleanup = settingsRepo.settings.first().playlistCleanup
        val songs = playlists.currentSongs(playlistId)
        val now = System.currentTimeMillis()
        val byIndex = LinkedHashMap<Int, CleanupCandidate>()
        var duplicateGroups = 0

        if (cleanup.checkDuplicates) {
            val groups = songs.withIndex().groupBy { (_, media) -> media.youtubeVideoId ?: media.mediaId }
                .values.filter { it.size > 1 }
            duplicateGroups = groups.size
            groups.forEach { occurrences ->
                occurrences.forEachIndexed { order, (index, media) ->
                    byIndex[index] = CleanupCandidate(
                        index = index,
                        media = media,
                        reason = CleanupReason.Duplicate,
                        firstOccurrence = order == 0,
                    )
                }
            }
        }

        if (cleanup.checkInactive) {
            val lastPlayed = playLog.lastPlayedAt()
            val cutoff = now - INACTIVE_AFTER_MS
            songs.forEachIndexed { index, media ->
                if (index !in byIndex) {
                    val last = lastPlayed[media.mediaId]
                    if (last == null || last < cutoff) {
                        byIndex[index] = CleanupCandidate(index, media, CleanupReason.Inactive)
                    }
                }
            }
        }

        if (cleanup.checkUnavailable) {
            songs.forEachIndexed { index, media ->
                _state.value = _state.value.copy(
                    scanning = true, scanDone = index, scanTotal = songs.size,
                )
                if (index !in byIndex && isUnavailable(media)) {
                    byIndex[index] = CleanupCandidate(index, media, CleanupReason.Unavailable)
                }
                if (index % 10 == 9) delay(30)
            }
        }

        val candidates = byIndex.values.sortedBy { it.index }
        var selected = candidates
            .filter { it.reason == CleanupReason.Duplicate && !it.firstOccurrence }
            .map { it.index }
            .toSet()
        var appliedCount: Int? = null
        if (cleanup.autoApplyDuplicates && selected.isNotEmpty()) {
            applyNow(candidates.filter { it.index in selected })
            appliedCount = selected.size
            selected = emptySet()
        }
        return PlaylistCleanupUiState(
            scanning = false,
            scanDone = songs.size,
            scanTotal = songs.size,
            candidates = candidates,
            selected = selected,
            appliedCount = appliedCount,
        )
    }

    /** True when the song's own address no longer resolves. Network trouble returns false. */
    private suspend fun isUnavailable(media: PlayableMedia): Boolean {
        val uri = media.uri
        return when {
            uri.startsWith("content://") -> runCatching {
                context.contentResolver.openInputStream(Uri.parse(uri))?.use { true } ?: false
            }.getOrDefault(false).not()
            uri.startsWith("file://") -> !java.io.File(Uri.parse(uri).path.orEmpty()).exists()
            uri.startsWith("/") -> !java.io.File(uri).exists()
            media.youtubeVideoId != null -> {
                val result = catalog.videoById(media.youtubeVideoId.orEmpty())
                result.isSuccess && result.getOrNull() == null
            }
            else -> false
        }
    }

    fun toggle(index: Int, remove: Boolean) {
        val current = _state.value
        _state.value = current.copy(
            selected = if (remove) current.selected + index else current.selected - index,
        )
    }

    fun selectSection(indices: List<Int>, select: Boolean) {
        val current = _state.value
        _state.value = current.copy(
            selected = if (select) current.selected + indices else current.selected - indices,
        )
    }

    fun apply() {
        val selected = _state.value.selected
        if (selected.isEmpty()) return
        val picked = _state.value.candidates.filter { it.index in selected }
        viewModelScope.launch {
            applyNow(picked)
            _state.value = _state.value.copy(selected = emptySet(), appliedCount = selected.size)
        }
        viewModelScope.launch { settingsRepo.setCleanupLastScanAt(System.currentTimeMillis()) }
    }

    /**
     * Removes the picked songs behind an undo snapshot. By mediaId, which is unique in a playlist:
     * scan indices go stale when the list changes (shared-playlist sync, a second apply) or skip
     * rows that could not be read, and would then delete the wrong song.
     */
    private suspend fun applyNow(picked: List<CleanupCandidate>) {
        val id = playlistId ?: return
        undoSnapshot = playlists.snapshotItems(id)
        picked.forEach { playlists.remove(id, it.media.mediaId) }
    }

    fun undo() {
        val id = playlistId ?: return
        val snapshot = undoSnapshot ?: return
        viewModelScope.launch {
            playlists.restoreItems(id, snapshot)
            undoSnapshot = null
            start(id)
        }
    }

    private companion object {
        const val INACTIVE_AFTER_MS = 90L * 24 * 60 * 60 * 1000
    }
}

/**
 * The cleanup preview for one playlist: what was found, what is ticked, and one Apply button
 * behind a confirmation. Applied cleanups offer Undo right here until the sheet closes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistCleanupSheet(
    playlistId: String,
    onDismiss: () -> Unit,
    viewModel: PlaylistCleanupViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmApply by remember { mutableStateOf(false) }
    LaunchedEffect(playlistId) { viewModel.start(playlistId) }

    ModalBottomSheet(containerColor = sheetContainer(), onDismissRequest = onDismiss) {
        Column(
            Modifier.navigationBarsPadding().padding(horizontal = 16.dp),
        ) {
            Text(
                stringResource(R.string.playlist_cleanup_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            when {
                state.failed -> MessageState(
                    Icons.Rounded.MusicNote,
                    stringResource(R.string.playlist_cleanup_failed),
                    null,
                )
                state.scanning -> {
                    Text(
                        stringResource(R.string.playlist_cleanup_scanning, state.scanDone, state.scanTotal),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.heightIn(8.dp))
                    LinearProgressIndicator(
                        progress = {
                            if (state.scanTotal > 0) state.scanDone.toFloat() / state.scanTotal else 0f
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.heightIn(24.dp))
                }
                state.appliedCount != null -> {
                    Text(
                        stringResource(R.string.playlist_cleanup_applied, state.appliedCount ?: 0),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(Modifier.heightIn(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.undo() }) {
                            Text(stringResource(R.string.playlist_cleanup_undo))
                        }
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(android.R.string.ok))
                        }
                    }
                    Spacer(Modifier.heightIn(24.dp))
                }
                state.candidates.isEmpty() -> {
                    MessageState(
                        Icons.Rounded.MusicNote,
                        stringResource(R.string.playlist_cleanup_empty),
                        null,
                    )
                }
                else -> {
                    val duplicates = state.candidates.filter { it.reason == CleanupReason.Duplicate }
                    val unavailable = state.candidates.filter { it.reason == CleanupReason.Unavailable }
                    val inactive = state.candidates.filter { it.reason == CleanupReason.Inactive }
                    Text(
                        stringResource(
                            R.string.playlist_cleanup_summary,
                            state.scanTotal,
                            duplicates.map { it.media.youtubeVideoId ?: it.media.mediaId }.distinct().size,
                            unavailable.size,
                            inactive.size,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        if (duplicates.isNotEmpty()) {
                            item(key = "dup-header") {
                                CleanupSectionHeader(
                                    title = stringResource(R.string.playlist_cleanup_duplicates),
                                    onSelectAll = {
                                        viewModel.selectSection(
                                            duplicates.filter { !it.firstOccurrence }.map { it.index },
                                            select = true,
                                        )
                                    },
                                    onDeselectAll = {
                                        viewModel.selectSection(duplicates.map { it.index }, select = false)
                                    },
                                )
                            }
                            val groups = duplicates.groupBy { it.media.youtubeVideoId ?: it.media.mediaId }
                            groups.forEach { (_, occurrences) ->
                                item(key = "dup-${occurrences.first().index}") {
                                    CleanupSongHeader(occurrences.first().media)
                                }
                                items(occurrences, key = { it.index }) { candidate ->
                                    CleanupRow(
                                        candidate = candidate,
                                        // Ticked = removed, like the other sections (Select all ticks).
                                        checked = candidate.index in state.selected,
                                        onCheckedChange = { remove ->
                                            viewModel.toggle(candidate.index, remove = remove)
                                        },
                                        trailing = stringResource(
                                            R.string.playlist_cleanup_position,
                                            candidate.index + 1,
                                        ),
                                    )
                                }
                            }
                        }
                        if (unavailable.isNotEmpty()) {
                            item(key = "unavail-header") {
                                CleanupSectionHeader(
                                    title = stringResource(R.string.playlist_cleanup_unavailable),
                                    onSelectAll = {
                                        viewModel.selectSection(unavailable.map { it.index }, select = true)
                                    },
                                    onDeselectAll = {
                                        viewModel.selectSection(unavailable.map { it.index }, select = false)
                                    },
                                )
                            }
                            items(unavailable, key = { it.index }) { candidate ->
                                CleanupRow(
                                    candidate = candidate,
                                    checked = candidate.index in state.selected,
                                    onCheckedChange = { remove ->
                                        viewModel.toggle(candidate.index, remove = remove)
                                    },
                                    trailing = null,
                                )
                            }
                        }
                        if (inactive.isNotEmpty()) {
                            item(key = "inactive-header") {
                                CleanupSectionHeader(
                                    title = stringResource(R.string.playlist_cleanup_inactive),
                                    onSelectAll = {
                                        viewModel.selectSection(inactive.map { it.index }, select = true)
                                    },
                                    onDeselectAll = {
                                        viewModel.selectSection(inactive.map { it.index }, select = false)
                                    },
                                )
                            }
                            items(inactive, key = { it.index }) { candidate ->
                                CleanupRow(
                                    candidate = candidate,
                                    checked = candidate.index in state.selected,
                                    onCheckedChange = { remove ->
                                        viewModel.toggle(candidate.index, remove = remove)
                                    },
                                    trailing = null,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.heightIn(8.dp))
                    Button(
                        onClick = { confirmApply = true },
                        enabled = state.selected.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(
                                R.string.playlist_cleanup_apply,
                                state.selected.size,
                            ),
                        )
                    }
                    Spacer(Modifier.heightIn(24.dp))
                }
            }
        }
    }

    if (confirmApply) {
        AlertDialog(
            onDismissRequest = { confirmApply = false },
            title = { Text(stringResource(R.string.playlist_cleanup_confirm_title)) },
            text = {
                Text(stringResource(R.string.playlist_cleanup_confirm_body, state.selected.size))
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmApply = false
                    viewModel.apply()
                }) {
                    Text(
                        stringResource(R.string.playlist_cleanup_apply, state.selected.size),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmApply = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun CleanupSectionHeader(title: String, onSelectAll: () -> Unit, onDeselectAll: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onSelectAll) { Text(stringResource(R.string.playlist_cleanup_select_all)) }
        TextButton(onClick = onDeselectAll) { Text(stringResource(R.string.playlist_cleanup_deselect_all)) }
    }
}

@Composable
private fun CleanupSongHeader(media: PlayableMedia) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(media.artworkUrl, null, Modifier.size(40.dp), shape = RoundedCornerShape(8.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                media.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                media.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CleanupRow(
    candidate: CleanupCandidate,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    trailing: String?,
) {
    Row(
        Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }
            .padding(start = 50.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                candidate.media.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(candidate.media.artist, trailing).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
    }
}
