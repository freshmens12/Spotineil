package com.spotineil.feature.settings

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.core.model.DownloadStatus
import kotlinx.serialization.Serializable

@Serializable data object DownloadsStorageRoute

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsStorageScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val tasks by viewModel.downloads.collectAsStateWithLifecycle()
    val summary = viewModel.storageSummary()
    val doneTasks = tasks.filter { it.status == DownloadStatus.Done }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_downloads_storage)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 24.dp),
        ) {
            item {
                Column(Modifier.padding(24.dp)) {
                    Text(stringResource(R.string.settings_storage_total), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        Formatter.formatFileSize(context, summary.totalBytes),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.settings_storage_breakdown, summary.songsCount, summary.videosCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (doneTasks.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = viewModel::clearFinishedDownloads, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.settings_storage_clear_finished))
                        }
                    }
                }
                HorizontalDivider()
            }
            item { Header(stringResource(R.string.settings_storage_folders)) }
            items(summary.folderBreakdown.entries.toList(), key = { it.key }) { (folder, bytes) ->
                ListItem(
                    headlineContent = { Text(folder) },
                    trailingContent = { Text(Formatter.formatFileSize(context, bytes), color = MaterialTheme.colorScheme.primary) },
                )
            }
            if (doneTasks.isNotEmpty()) {
                item { Header(stringResource(R.string.settings_storage_files)) }
                items(doneTasks, key = { it.id }) { task ->
                    ListItem(
                        headlineContent = { Text(task.title, maxLines = 1) },
                        supportingContent = { Text(task.artist, maxLines = 1) },
                        trailingContent = {
                            IconButton(onClick = { viewModel.removeDownload(task.id) }) {
                                Icon(Icons.Rounded.Delete, stringResource(R.string.settings_storage_delete))
                            }
                        },
                    )
                }
            }
        }
    }
}