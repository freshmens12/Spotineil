package com.spotineil.core.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotineil.core.data.repository.AutoDownloadRepository
import com.spotineil.core.designsystem.theme.dialogContainer
import com.spotineil.core.model.AutoDownloadSource
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class KeepDownloadedViewModel @Inject constructor(
    private val rules: AutoDownloadRepository,
) : ViewModel() {
    fun isOn(id: String): StateFlow<Boolean> =
        rules.isOn(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun turnOn(source: AutoDownloadSource, name: String) = viewModelScope.launch { rules.turnOn(source, name) }
    fun turnOff(id: String) = viewModelScope.launch { rules.turnOff(id) }
}

/**
 * "Keep downloaded" for a playlist or Liked Songs: anything added to it is saved to the phone by
 * itself, in the file type picked in Settings → Downloads. Asks before turning it on.
 */
@Composable
fun KeepDownloadedButton(
    source: AutoDownloadSource,
    name: String,
    modifier: Modifier = Modifier,
    viewModel: KeepDownloadedViewModel = hiltViewModel(),
) {
    if (name.isBlank()) return
    val flow = remember(source.id) { viewModel.isOn(source.id) }
    val on by flow.collectAsStateWithLifecycle()
    var asking by remember { mutableStateOf(false) }

    IconButton(
        onClick = { if (on) viewModel.turnOff(source.id) else asking = true },
        modifier = modifier.testTag("keep_downloaded"),
    ) {
        Icon(
            Icons.Rounded.DownloadForOffline,
            stringResource(if (on) R.string.ui_keep_downloaded_on else R.string.ui_keep_downloaded),
            tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (asking) {
        AlertDialog(
            containerColor = dialogContainer(),
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.ui_keep_downloaded_title, name)) },
            text = { Text(stringResource(R.string.ui_keep_downloaded_body)) },
            confirmButton = {
                TextButton(onClick = { viewModel.turnOn(source, name); asking = false }) {
                    Text(stringResource(R.string.ui_keep_downloaded_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { asking = false }) { Text(stringResource(R.string.ui_keep_downloaded_cancel)) }
            },
        )
    }
}
