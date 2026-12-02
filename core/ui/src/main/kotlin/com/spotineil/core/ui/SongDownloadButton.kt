package com.spotineil.core.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.MaterialTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.hilt.navigation.compose.hiltViewModel
import com.spotineil.core.model.DownloadFormat
import com.spotineil.core.model.PlayableMedia

/**
 * A Download button for [media], or nothing when it can't be downloaded. It asks the same way as
 * the cover and the song menu: the song or its music video, and the kind of file.
 */
@Composable
fun SongDownloadButton(media: PlayableMedia?, modifier: Modifier = Modifier, viewModel: SongActionsViewModel = hiltViewModel()) {
    if (media == null || !viewModel.canDownload(media)) return
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    // The song the sheet was opened for: it stays that one when the next song starts.
    var withVideo by remember { mutableStateOf<PlayableMedia?>(null) }
    var askingFormat by remember { mutableStateOf<PlayableMedia?>(null) }
    IconButton(
        onClick = {
            when {
                viewModel.canHaveVideo(media) -> withVideo = media
                downloads?.ask == true -> askingFormat = media
                else -> viewModel.download(media)
            }
        },
        modifier = modifier.testTag("player_download"),
    ) {
        Icon(Icons.Rounded.Download, stringResource(R.string.ui_download), tint = MaterialTheme.colorScheme.onSurface)
    }
    withVideo?.let { picked ->
        VideoDownloadSheet(picked, onDismiss = { withVideo = null }, onSong = { viewModel.download(picked, it) })
    }
    askingFormat?.let { picked ->
        SongDownloadSheet(
            picked,
            usual = downloads?.format ?: DownloadFormat.Automatic,
            onDownload = { viewModel.download(picked, it) },
            onDismiss = { askingFormat = null },
        )
    }
}
