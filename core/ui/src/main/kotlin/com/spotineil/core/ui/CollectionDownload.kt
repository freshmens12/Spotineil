package com.spotineil.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.designsystem.theme.dialogContainer
import com.spotineil.core.model.DownloadFormat
import com.spotineil.core.model.DownloadSettings
import com.spotineil.core.model.PlayableMedia
import com.spotineil.core.player.youtube.YouTubeDownloader
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class CollectionDownloadViewModel @Inject constructor(
    private val downloader: YouTubeDownloader,
    settings: SettingsRepository,
) : ViewModel() {
    val downloads: StateFlow<DownloadSettings?> = settings.settings.map { it.downloads }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun downloadable(songs: List<PlayableMedia>): List<PlayableMedia> = songs.filter(downloader::canDownload)
    fun download(name: String, songs: List<PlayableMedia>, format: DownloadFormat?): Int = downloader.downloadCollection(name, songs, format)
}

/**
 * Downloads a whole album or playlist into its own folder named [name] (inside the downloads folder),
 * the songs numbered in order and with a playlist file. Asks first; hidden when none can be saved.
 */
@Composable
fun DownloadCollectionButton(
    name: String,
    songs: List<PlayableMedia>,
    modifier: Modifier = Modifier,
    viewModel: CollectionDownloadViewModel = hiltViewModel(),
) {
    val downloadable = remember(songs) { viewModel.downloadable(songs) }
    if (downloadable.isEmpty() || name.isBlank()) return
    var asking by remember { mutableStateOf(false) }
    IconButton(onClick = { asking = true }, modifier = modifier.testTag("download_collection")) {
        Icon(Icons.Rounded.Download, stringResource(R.string.ui_download_all))
    }
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    if (asking) {
        val ask = downloads?.ask == true
        var format by rememberSaveable(downloads?.format) { mutableStateOf(downloads?.format ?: DownloadFormat.Automatic) }
        AlertDialog(
            containerColor = dialogContainer(),
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.ui_download_all_title, name)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        pluralStringResource(
                            R.plurals.ui_download_all_body,
                            downloadable.size,
                            downloadable.size,
                            com.spotineil.core.player.youtube.YouTubeDownloader.folderName(name),
                        ),
                    )
                    // One choice for all of them.
                    if (ask) SongFormatPicker(format, { format = it }, Modifier.padding(top = 16.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = { asking = false; viewModel.download(name, downloadable, format.takeIf { ask }) }, modifier = Modifier.testTag("download_collection_confirm")) {
                    Text(stringResource(R.string.ui_download))
                }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(R.string.ui_cancel)) } },
        )
    }
}
