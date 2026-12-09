package com.spotineil.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotineil.core.designsystem.component.ErrorState
import com.spotineil.core.designsystem.component.MessageState
import com.spotineil.core.designsystem.component.SkeletonTrackRow
import com.spotineil.core.designsystem.component.TrackRow
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.model.SmartPlaylist

/**
 * One smart playlist: the songs it works out right now, with play and shuffle.
 * Nothing here is stored — the list is built again every time you open it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartPlaylistDetailRoute(
    route: SmartPlaylistRoute,
    onBack: (() -> Unit)?,
    viewModel: SmartPlaylistViewModel = hiltViewModel(),
) = SmartPlaylistDetail(route.playlist ?: SmartPlaylist.RecentlyAdded, onBack, viewModel)

/** The same screen shown in the right-hand pane on a tablet, where there is no back button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartPlaylistDetail(
    playlist: SmartPlaylist,
    onBack: (() -> Unit)?,
    viewModel: SmartPlaylistViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val nowPlaying by viewModel.nowPlayingMediaId.collectAsStateWithLifecycle()

    LaunchedEffect(playlist) { viewModel.load(playlist) }

    val tracks: List<PlayableMedia> =
        (state as? SmartPlaylistUiState.Loaded)?.tracks ?: emptyList()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(playlist.titleRes()), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) }
                    }
                },
                actions = {
                    IconButton(enabled = tracks.isNotEmpty(), onClick = { viewModel.playAll(tracks, shuffle = true) }) {
                        Icon(Icons.Rounded.Shuffle, stringResource(R.string.library_shuffle))
                    }
                    IconButton(enabled = tracks.isNotEmpty(), onClick = { viewModel.playAll(tracks, shuffle = false) }) {
                        Icon(Icons.Rounded.PlayArrow, stringResource(R.string.library_play))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 16.dp),
        ) {
            item { SmartPlaylistSummary(playlist, tracks.size) }
            when (val s = state) {
                is SmartPlaylistUiState.Loading -> item { Column { repeat(8) { SkeletonTrackRow() } } }
                is SmartPlaylistUiState.Failed ->
                    item { ErrorState(s.error, onRetry = { viewModel.load(playlist, force = true) }) }
                is SmartPlaylistUiState.Loaded -> if (s.tracks.isEmpty()) {
                    item {
                        MessageState(
                            playlist.icon(),
                            stringResource(R.string.library_empty),
                            stringResource(playlist.descriptionRes()),
                        )
                    }
                } else {
                    items(s.tracks.size, key = { i -> "${s.tracks[i].mediaId}:$i" }) { i ->
                        val track = s.tracks[i]
                        TrackRow(
                            track.title,
                            track.artist,
                            onClick = { viewModel.play(s.tracks, i) },
                            imageUrl = track.artworkUrl,
                            index = i + 1,
                            isCurrent = track.mediaId == nowPlaying,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartPlaylistSummary(playlist: SmartPlaylist, count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SmartPlaylistBadge(playlist, size = 72.dp)
        Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(playlist.descriptionRes()), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.smart_playlist_songs_count, count),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
