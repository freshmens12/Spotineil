package com.spotineil.feature.discover.free

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import com.spotineil.core.data.repository.CustomSmartPlaylistRepository
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.component.MessageState
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.core.designsystem.theme.dialogContainer
import com.spotineil.core.designsystem.theme.menuContainer
import com.spotineil.core.model.CustomSmartPlaylist
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.SmartPlaylist
import com.spotineil.core.model.SmartPlaylistRules
import com.spotineil.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// Built-in smart playlist wording and icons, copied from feature/library (a feature never imports
// another feature) and kept in the discover strings.
private fun SmartPlaylist.titleRes(): Int = when (this) {
    SmartPlaylist.RecentlyAdded -> R.string.smart_recently_added
    SmartPlaylist.NeverPlayed -> R.string.smart_never_played
    SmartPlaylist.TopOfMonth -> R.string.smart_top_month
    SmartPlaylist.TopOfYear -> R.string.smart_top_year
    SmartPlaylist.TopAllTime -> R.string.smart_top_all_time
    SmartPlaylist.ForgottenGems -> R.string.smart_forgotten_gems
}

private fun SmartPlaylist.descriptionRes(): Int = when (this) {
    SmartPlaylist.RecentlyAdded -> R.string.smart_recently_added_desc
    SmartPlaylist.NeverPlayed -> R.string.smart_never_played_desc
    SmartPlaylist.TopOfMonth -> R.string.smart_top_month_desc
    SmartPlaylist.TopOfYear -> R.string.smart_top_year_desc
    SmartPlaylist.TopAllTime -> R.string.smart_top_all_time_desc
    SmartPlaylist.ForgottenGems -> R.string.smart_forgotten_gems_desc
}

private fun SmartPlaylist.icon(): ImageVector = when (this) {
    SmartPlaylist.RecentlyAdded -> Icons.Rounded.Schedule
    SmartPlaylist.NeverPlayed -> Icons.Rounded.VisibilityOff
    SmartPlaylist.TopOfMonth -> Icons.Rounded.TrendingUp
    SmartPlaylist.TopOfYear -> Icons.Rounded.Star
    SmartPlaylist.TopAllTime -> Icons.Rounded.EmojiEvents
    SmartPlaylist.ForgottenGems -> Icons.Rounded.AutoAwesome
}

@HiltViewModel
class SmartPlaylistsViewModel @Inject constructor(
    private val repo: CustomSmartPlaylistRepository,
) : ViewModel() {
    val custom: StateFlow<List<CustomSmartPlaylist>> =
        repo.custom.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _counts = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** How many songs each of the person's smart playlists matches right now. */
    val counts: StateFlow<Map<String, Int>> = _counts

    init {
        viewModelScope.launch {
            repo.custom.collect { list ->
                _counts.value = list.associate { p ->
                    p.id to runCatching { repo.tracks(p, limit = 500).size }.getOrDefault(0)
                }
            }
        }
    }

    /** Saves [playlist] (new or edited); a new one gets a fresh id and is handed to [created]. */
    fun save(playlist: CustomSmartPlaylist, isNew: Boolean, created: (String) -> Unit) = viewModelScope.launch {
        val saved = if (isNew) playlist.copy(id = UUID.randomUUID().toString(), createdAt = System.currentTimeMillis()) else playlist
        repo.save(saved)
        if (isNew) created(saved.id)
    }

    fun delete(id: String) = viewModelScope.launch { repo.delete(id) }
}

@HiltViewModel
class SmartPlaylistDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: CustomSmartPlaylistRepository,
    private val freePlayer: FreePlayer,
) : ViewModel() {
    val id: String = savedState.toRoute<FreeSmartPlaylistRoute>().id
    val builtIn: SmartPlaylist? = SmartPlaylist.getById(id)
    val custom: StateFlow<CustomSmartPlaylist?> = repo.custom
        .map { list -> list.firstOrNull { it.id == id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _tracks = MutableStateFlow<List<PlayableMedia>?>(null)
    val tracks: StateFlow<List<PlayableMedia>?> = _tracks

    /** Works the list out again from the saved songs and the rules. */
    fun load() = viewModelScope.launch {
        _tracks.value = runCatching {
            if (builtIn != null) {
                repo.builtInTracks(builtIn)
            } else {
                repo.custom.first().firstOrNull { it.id == id }?.let { repo.tracks(it) }.orEmpty()
            }
        }.getOrDefault(emptyList())
    }

    fun play(list: List<PlayableMedia>, index: Int): Boolean = freePlayer.playMixed(list, index)
}

@Composable
fun SmartPlaylistsScreen(nav: FreeNavigation, viewModel: SmartPlaylistsViewModel = hiltViewModel()) {
    val custom by viewModel.custom.collectAsStateWithLifecycle()
    val counts by viewModel.counts.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<CustomSmartPlaylist?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<CustomSmartPlaylist?>(null) }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = nav.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.free_back)) }
            Text(
                stringResource(R.string.smart_playlists_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        }
        LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 16.dp)) {
            item(key = "new") {
                LibraryRow(
                    stringResource(R.string.smart_new),
                    stringResource(R.string.smart_playlists_desc),
                    { creating = true },
                ) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(28.dp))
                    }
                }
            }
            item(key = "builtInHeader") { SectionLabel(stringResource(R.string.smart_built_in)) }
            items(SmartPlaylist.all, key = { "builtin:" + it.id }) { playlist ->
                LibraryRow(
                    stringResource(playlist.titleRes()),
                    stringResource(playlist.descriptionRes()),
                    { nav.onSmartPlaylist(playlist.id) },
                ) { m ->
                    Box(m.background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Icon(playlist.icon(), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                    }
                }
            }
            item(key = "mineHeader") { SectionLabel(stringResource(R.string.smart_mine)) }
            items(custom, key = { "custom:" + it.id }) { p ->
                CustomSmartPlaylistRow(
                    playlist = p,
                    count = counts[p.id] ?: 0,
                    onOpen = { nav.onSmartPlaylist(p.id) },
                    onEdit = { editing = p },
                    onDelete = { deleting = p },
                )
            }
        }
    }

    if (creating || editing != null) {
        SmartPlaylistEditorDialog(
            initial = editing,
            onDismiss = { creating = false; editing = null },
            onSave = { playlist ->
                val isNew = editing == null
                creating = false
                editing = null
                viewModel.save(playlist, isNew) { id -> nav.onSmartPlaylist(id) }
            },
        )
    }
    deleting?.let { p ->
        AlertDialog(
            containerColor = dialogContainer(),
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.smart_delete_title)) },
            text = { Text(stringResource(R.string.smart_delete_body, p.name)) },
            confirmButton = {
                TextButton(onClick = { deleting = null; viewModel.delete(p.id) }) {
                    Text(stringResource(R.string.smart_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun CustomSmartPlaylistRow(
    playlist: CustomSmartPlaylist,
    count: Int,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(64.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(playlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                pluralStringResource(R.plurals.smart_songs_count, count, count),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, stringResource(R.string.playlist_options)) }
            DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = menuContainer()) {
                DropdownMenuItem(text = { Text(stringResource(R.string.smart_edit)) }, onClick = { menu = false; onEdit() })
                DropdownMenuItem(text = { Text(stringResource(R.string.smart_delete)) }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

/** Rules editor for a smart playlist; [initial] null makes a new one. */
@Composable
private fun SmartPlaylistEditorDialog(
    initial: CustomSmartPlaylist?,
    onDismiss: () -> Unit,
    onSave: (CustomSmartPlaylist) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var artist by remember { mutableStateOf(initial?.rules?.artist.orEmpty()) }
    var year by remember { mutableStateOf(initial?.rules?.addedYear?.toString().orEmpty()) }
    var played by remember { mutableStateOf(initial?.rules?.playedWithinDays?.takeIf { it > 0 }?.toString().orEmpty()) }
    var notPlayed by remember { mutableStateOf(initial?.rules?.notPlayedWithinDays?.takeIf { it > 0 }?.toString().orEmpty()) }
    var minDuration by remember { mutableStateOf(initial?.rules?.minDurationSec?.takeIf { it > 0 }?.toString().orEmpty()) }
    var maxDuration by remember { mutableStateOf(initial?.rules?.maxDurationSec?.takeIf { it > 0 }?.toString().orEmpty()) }

    fun digits(s: String, max: Int) = s.filter { it.isDigit() }.take(max)

    AlertDialog(
        containerColor = dialogContainer(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.smart_new else R.string.smart_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.smart_name)) }, singleLine = true)
                OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text(stringResource(R.string.smart_artist)) }, singleLine = true)
                OutlinedTextField(value = year, onValueChange = { year = digits(it, 4) }, label = { Text(stringResource(R.string.smart_added_year)) }, singleLine = true)
                OutlinedTextField(value = played, onValueChange = { played = digits(it, 4) }, label = { Text(stringResource(R.string.smart_played_within)) }, singleLine = true)
                OutlinedTextField(value = notPlayed, onValueChange = { notPlayed = digits(it, 4) }, label = { Text(stringResource(R.string.smart_not_played_within)) }, singleLine = true)
                OutlinedTextField(value = minDuration, onValueChange = { minDuration = digits(it, 6) }, label = { Text(stringResource(R.string.smart_min_duration)) }, singleLine = true)
                OutlinedTextField(value = maxDuration, onValueChange = { maxDuration = digits(it, 6) }, label = { Text(stringResource(R.string.smart_max_duration)) }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    val rules = SmartPlaylistRules(
                        artist = artist.trim().takeIf { it.isNotEmpty() },
                        addedYear = year.toIntOrNull()?.takeIf { it in 1..9999 },
                        playedWithinDays = played.toIntOrNull()?.takeIf { it > 0 },
                        notPlayedWithinDays = notPlayed.toIntOrNull()?.takeIf { it > 0 },
                        minDurationSec = minDuration.toIntOrNull()?.takeIf { it > 0 },
                        maxDurationSec = maxDuration.toIntOrNull()?.takeIf { it > 0 },
                    )
                    onSave(
                        initial?.copy(name = name.trim(), rules = rules)
                            ?: CustomSmartPlaylist(id = UUID.randomUUID().toString(), name = name.trim(), createdAt = System.currentTimeMillis(), rules = rules),
                    )
                },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun SmartPlaylistDetailScreen(
    nav: FreeNavigation,
    viewModel: SmartPlaylistDetailViewModel = hiltViewModel(),
) {
    val custom by viewModel.custom.collectAsStateWithLifecycle()
    val tracks by viewModel.tracks.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel.id, custom?.rules) { viewModel.load() }

    val title = viewModel.builtIn?.let { stringResource(it.titleRes()) } ?: custom?.name.orEmpty()
    val description = viewModel.builtIn?.let { stringResource(it.descriptionRes()) } ?: stringResource(R.string.smart_playlists_desc)
    val list = tracks.orEmpty()

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = nav.onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.free_back)) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(pluralStringResource(R.plurals.smart_songs_count, list.size, list.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (tracks != null && list.isEmpty()) {
            MessageState(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.smart_empty), description)
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 16.dp)) {
                item(key = "desc") {
                    Text(
                        description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                item(key = "actions") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { if (viewModel.play(list, 0)) nav.onYouTubePlayer() }, enabled = list.isNotEmpty(), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.free_play), Modifier.padding(start = 6.dp))
                        }
                        OutlinedButton(onClick = { if (viewModel.play(list.shuffled(), 0)) nav.onYouTubePlayer() }, enabled = list.isNotEmpty(), modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp))
                            Text(stringResource(R.string.free_shuffle), Modifier.padding(start = 6.dp))
                        }
                    }
                }
                items(list.size, key = { i -> "${list[i].mediaId}:$i" }) { i ->
                    val m = list[i]
                    Row(
                        Modifier.fillMaxWidth().clickable { if (viewModel.play(list, i)) nav.onYouTubePlayer() }
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(m.artworkUrl, null, Modifier.size(48.dp), shape = RoundedCornerShape(4.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(m.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                m.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
