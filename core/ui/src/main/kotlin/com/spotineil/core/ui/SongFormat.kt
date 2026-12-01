package com.spotineil.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spotineil.core.designsystem.theme.sheetContainer
import com.spotineil.core.model.DownloadFormat
import com.spotineil.core.model.PlayableMedia

@StringRes
fun songFormatName(format: DownloadFormat): Int = when (format) {
    DownloadFormat.Automatic -> R.string.ui_song_format_auto
    DownloadFormat.Mp3 -> R.string.ui_song_format_mp3
    DownloadFormat.M4a -> R.string.ui_song_format_m4a
}

/** What a kind of song file is good for. */
@StringRes
fun songFormatHint(format: DownloadFormat): Int = when (format) {
    DownloadFormat.Automatic -> R.string.ui_song_format_auto_desc
    DownloadFormat.Mp3 -> R.string.ui_song_format_mp3_desc
    DownloadFormat.M4a -> R.string.ui_song_format_m4a_desc
}

/** The kinds of song files to pick from, and what the picked one is good for. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SongFormatPicker(selected: DownloadFormat, onSelect: (DownloadFormat) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(stringResource(R.string.ui_video_format), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DownloadFormat.entries.forEach { f ->
                FilterChip(
                    selected = f == selected,
                    onClick = { onSelect(f) },
                    label = { Text(stringResource(songFormatName(f))) },
                    modifier = Modifier.testTag("song_format_${f.name}"),
                )
            }
        }
        Text(
            stringResource(songFormatHint(selected)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
}

/** Asks which kind of file to save a song as, starting with [usual] (the one in Settings). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongDownloadSheet(media: PlayableMedia, usual: DownloadFormat, onDownload: (DownloadFormat) -> Unit, onDismiss: () -> Unit) {
    var format by rememberSaveable(media.mediaId) { mutableStateOf(usual) }
    ModalBottomSheet(
        containerColor = sheetContainer(),
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
                .testTag("song_download_sheet"),
        ) {
            Text(stringResource(R.string.ui_download), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                media.title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            SongFormatPicker(format, { format = it }, Modifier.padding(top = 12.dp))
            Button(
                onClick = { onDownload(format); onDismiss() },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("download_song"),
            ) { Text(stringResource(R.string.ui_download_song_button)) }
        }
    }
}
