package com.spotineil.feature.player

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotineil.core.designsystem.component.CoverImage
import com.spotineil.core.designsystem.theme.sheetContainer
import com.spotineil.core.designsystem.component.MessageState
import com.spotineil.core.model.SavedLyricLine
import java.util.Locale

/**
 * The personal lyrics collection: lines saved by long-pressing them in the lyrics panel,
 * grouped by song. Tapping a line plays its song; each line can be shared as a picture or
 * deleted. Kept on this phone only (see LyricsSyncRepository).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedLyricsSheet(viewModel: LyricsViewModel, onDismiss: () -> Unit) {
    val lines by viewModel.savedLines.collectAsStateWithLifecycle()
    val context = LocalContext.current

    ModalBottomSheet(containerColor = sheetContainer(), onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().heightIn(min = 240.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.player_saved_lines_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                if (lines.isNotEmpty()) {
                    Text(
                        lines.size.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (lines.isEmpty()) {
                MessageState(
                    Icons.Rounded.Share,
                    stringResource(R.string.player_saved_lines_empty),
                    null,
                )
            } else {
                LazyColumn(Modifier.fillMaxWidth()) {
                    lines.groupBy { it.mediaId }.entries.forEach { (_, group) ->
                        item(key = "song-${group.first().createdAtEpochMs}") {
                            SavedLineSongHeader(group.first())
                        }
                        items(group, key = { it.createdAtEpochMs }) { entry ->
                            SavedLineRow(
                                entry = entry,
                                onPlay = {
                                    viewModel.playSavedLine(entry)
                                    onDismiss()
                                },
                                onShare = {
                                    shareLyricLine(context, entry.text, entry.title, entry.artist)
                                },
                                onDelete = { viewModel.deleteSavedLine(entry) },
                            )
                        }
                    }
                    item { Spacer(Modifier.heightIn(8.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SavedLineSongHeader(entry: SavedLyricLine) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverImage(entry.artworkUrl, null, Modifier.size(44.dp), shape = RoundedCornerShape(8.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                entry.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SavedLineRow(
    entry: SavedLyricLine,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(start = 72.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                entry.text,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                formatLineTime(entry.timeMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onShare) {
            Icon(Icons.Rounded.Share, stringResource(R.string.player_saved_line_share))
        }
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Rounded.Delete,
                stringResource(R.string.player_saved_line_delete),
                tint = MaterialTheme.colorScheme.error,
            )
        }
    }
}

private fun formatLineTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0) / 1000)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%d:%02d", minutes, seconds)
}
