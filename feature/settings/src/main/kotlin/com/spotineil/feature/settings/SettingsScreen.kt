package com.spotineil.feature.settings

import com.spotineil.core.designsystem.theme.dialogContainer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.platform.testTag
import com.spotineil.core.ui.descriptionRes
import com.spotineil.core.ui.labelRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.InputChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.ui.platform.LocalContext
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import com.spotineil.core.designsystem.theme.appFontFamily
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.core.model.AccentColor
import com.spotineil.core.model.AppLanguage
import com.spotineil.core.model.ThemeMode
import com.spotineil.core.model.TransitionMode
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Share
import kotlinx.serialization.Serializable

@Serializable data object SettingsRoute
@Serializable data object LicensesRoute
@Serializable data object AboutRoute

/** Not advertised anywhere: opened by tapping the version five times in About. */
@Serializable data object DiagnosticsRoute
@Serializable data object EqualizerRoute

fun NavController.navigateToSettings() = navigate(SettingsRoute)

fun NavGraphBuilder.settingsScreens(
    navController: NavController,
    onMessage: (String) -> Unit,
    onSpotifyConnect: () -> Unit,
    onSpotifyLibrary: () -> Unit,
) {
    composable<SettingsRoute> {
        SettingsRoute(onBack = { navController.popBackStack() }, onAbout = { navController.navigate(AboutRoute) }, onEqualizer = { navController.navigate(EqualizerRoute) }, onStorage = { navController.navigate(DownloadsStorageRoute) }, onSpotifyConnect = onSpotifyConnect, onSpotifyLibrary = onSpotifyLibrary, onMessage = onMessage)
    }
    composable<LicensesRoute> { LicensesScreen(onBack = { navController.popBackStack() }) }
    composable<AboutRoute> {
        AboutScreen(
            onBack = { navController.popBackStack() },
            onLicenses = { navController.navigate(LicensesRoute) },
            onDiagnostics = { navController.navigate(DiagnosticsRoute) },
        )
    }
    composable<DiagnosticsRoute> { DiagnosticsScreen(onBack = { navController.popBackStack() }) }
    composable<EqualizerRoute> { EqualizerScreen(onBack = { navController.popBackStack() }) }
    composable<DownloadsStorageRoute> { DownloadsStorageScreen(onBack = { navController.popBackStack() }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onAbout: () -> Unit,
    onEqualizer: () -> Unit,
    onStorage: () -> Unit,
    onSpotifyConnect: () -> Unit,
    onSpotifyLibrary: () -> Unit,
    onMessage: (String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.state.collectAsStateWithLifecycle()
    val loggedIn by viewModel.isLoggedIn.collectAsStateWithLifecycle()
    val spotifyConnected by viewModel.spotifyConnected.collectAsStateWithLifecycle()
    val spotifyName by viewModel.spotifyName.collectAsStateWithLifecycle()
    val summary by viewModel.storageSummary.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val clearedMsg = stringResource(R.string.settings_cache_cleared)
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.cacheCleared.collect { onMessage(clearedMsg) } }
    LaunchedEffect(Unit) { viewModel.backupMessage.collect { onMessage(it) } }
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(viewModel::exportBackup) }
    // Settings → Downloads → Save to: Android's folder picker.
    val folderLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
    ) { tree -> tree?.let { viewModel.setDownloadFolder(settings.downloads, it) } }
    val videoFolderLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree(),
    ) { tree -> tree?.let { viewModel.setVideoFolder(settings.downloads, it) } }
    val restoreLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(viewModel::restoreBackup) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 24.dp),
        ) {
            item { Header(stringResource(R.string.settings_account)) }
            item { PanelAccountRow(onMessage) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_spotify)) },
                    supportingContent = {
                        Text(
                            if (spotifyConnected) stringResource(R.string.settings_spotify_connected, spotifyName.orEmpty())
                            else stringResource(R.string.settings_spotify_desc),
                        )
                    },
                    leadingContent = { Icon(Icons.Rounded.LibraryMusic, contentDescription = stringResource(R.string.settings_spotify)) },
                    modifier = Modifier.clickable { if (spotifyConnected) dialog = "spotify" else onSpotifyConnect() },
                )
            }
            item { Header(stringResource(R.string.settings_appearance)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_theme)) },
                    supportingContent = { Text(stringResource(settings.themeMode.label())) },
                    modifier = Modifier.clickable { dialog = "theme" },
                )
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(stringResource(R.string.settings_accent), style = MaterialTheme.typography.bodyLarge)
                    LazyRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(AccentColor.entries.toList(), key = { it.name }) { accent ->
                            val selected = accent == settings.accent
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(accent.argb))
                                    .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                    .clickable { viewModel.setAccent(accent) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) Icon(Icons.Rounded.Check, accent.name, tint = Color.Black)
                            }
                        }
                    }
                }
            }

            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_text_size)) },
                    supportingContent = { Text(stringResource(R.string.settings_text_size_desc)) },
                    trailingContent = { Text(stringResource(settings.textSize.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "textsize" }.testTag("settings_text_size"),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_font)) },
                    supportingContent = { Text(stringResource(settings.font.label())) },
                    modifier = Modifier.clickable { dialog = "font" }.testTag("settings_font"),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_text_color)) },
                    supportingContent = { Text(stringResource(R.string.settings_text_color_desc)) },
                    trailingContent = { Text(stringResource(settings.textColor.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "textcolor" }.testTag("settings_text_color"),
                )
            }

            // Wallpaper colours are an Android 12 feature: on 10 and 11 the switch would do nothing.
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_use_system_colors)) },
                        supportingContent = { Text(stringResource(R.string.settings_use_system_colors_desc)) },
                        trailingContent = { Switch(settings.useSystemColors, viewModel::setUseSystemColors) },
                        modifier = Modifier.clickable { viewModel.setUseSystemColors(!settings.useSystemColors) }.testTag("settings_use_system_colors"),
                    )
                }
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(com.spotineil.core.ui.R.string.ui_cover_style)) },
                    supportingContent = { Text(stringResource(settings.coverStyle.descriptionRes())) },
                    trailingContent = { Text(stringResource(settings.coverStyle.labelRes()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "cover" }.testTag("settings_cover_style"),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(com.spotineil.core.ui.R.string.ui_visualizer)) },
                    supportingContent = { Text(stringResource(R.string.settings_cover_visualizer_desc)) },
                    trailingContent = {
                        Text(
                            stringResource(
                                if (settings.visualizerEnabled) settings.visualizerStyle.labelRes()
                                else com.spotineil.core.ui.R.string.ui_visualizer_off,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    modifier = Modifier.clickable { dialog = "covervisualizer" }.testTag("settings_cover_visualizer"),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_animated_artwork)) },
                    supportingContent = { Text(stringResource(R.string.settings_animated_artwork_desc)) },
                    trailingContent = { Switch(settings.animatedArtwork, viewModel::setAnimatedArtwork) },
                    modifier = Modifier.clickable { viewModel.setAnimatedArtwork(!settings.animatedArtwork) }.testTag("settings_animated_artwork"),
                )
            }

            item { Header(stringResource(R.string.settings_playback)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lock_screen_lyrics)) },
                    supportingContent = { Text(stringResource(R.string.settings_lock_screen_lyrics_desc)) },
                    trailingContent = { Switch(settings.lockScreenLyrics, viewModel::setLockScreenLyrics) },
                    modifier = Modifier.clickable { viewModel.setLockScreenLyrics(!settings.lockScreenLyrics) }.testTag("settings_lock_screen_lyrics"),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_transition)) },
                    supportingContent = { Text(stringResource(settings.transition.description())) },
                    trailingContent = { Text(stringResource(settings.transition.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "transition" },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_equalizer)) },
                    supportingContent = {
                        Text(
                            if (settings.audio.eqEnabled) stringResource(settings.audio.eqPreset.label())
                            else stringResource(R.string.settings_off),
                        )
                    },
                    modifier = Modifier.clickable(onClick = onEqualizer),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_leveling)) },
                    supportingContent = { Text(stringResource(R.string.settings_leveling_desc)) },
                    trailingContent = { Switch(settings.audio.volumeLeveling, { viewModel.setAudio(settings.audio.copy(volumeLeveling = it)) }) },
                    modifier = Modifier.clickable { viewModel.setAudio(settings.audio.copy(volumeLeveling = !settings.audio.volumeLeveling)) },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_skip_silence)) },
                    supportingContent = { Text(stringResource(R.string.settings_skip_silence_desc)) },
                    trailingContent = { Switch(settings.audio.skipSilence, { viewModel.setAudio(settings.audio.copy(skipSilence = it)) }) },
                    modifier = Modifier.clickable { viewModel.setAudio(settings.audio.copy(skipSilence = !settings.audio.skipSilence)) },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_podcast_speed)) },
                    supportingContent = { Text(stringResource(R.string.settings_podcast_speed_desc)) },
                    trailingContent = { Text(speedLabel(settings.audio.podcastSpeed), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "speed" },
                )
            }

            item { Header(stringResource(R.string.settings_downloads)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_downloads_storage)) },
                    supportingContent = { Text(stringResource(R.string.settings_storage_total) + ": " + Formatter.formatShortFileSize(context, summary.totalBytes)) },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    modifier = Modifier.clickable(onClick = onStorage),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_download_format)) },
                    supportingContent = { Text(stringResource(com.spotineil.core.ui.songFormatHint(settings.downloads.format))) },
                    trailingContent = {
                        Text(stringResource(com.spotineil.core.ui.songFormatName(settings.downloads.format)), color = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.clickable { dialog = "dlformat" },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_download_ask)) },
                    supportingContent = { Text(stringResource(R.string.settings_download_ask_desc)) },
                    trailingContent = {
                        Switch(settings.downloads.ask, { viewModel.setDownloads(settings.downloads.copy(ask = it)) }, Modifier.testTag("settings_download_ask"))
                    },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_download_folder)) },
                    supportingContent = {
                        Text(settings.downloads.folderName ?: stringResource(R.string.settings_download_folder_default))
                    },
                    trailingContent = {
                        if (settings.downloads.folderUri != null) {
                            androidx.compose.material3.TextButton(onClick = { viewModel.setDownloadFolder(settings.downloads, null) }) {
                                Text(stringResource(R.string.settings_download_folder_reset))
                            }
                        } else {
                            Text(stringResource(R.string.settings_download_folder_change), color = MaterialTheme.colorScheme.primary)
                        }
                    },
                    modifier = Modifier
                        .clickable {
                            try {
                                folderLauncher.launch(null)
                            } catch (_: android.content.ActivityNotFoundException) {
                                onMessage(context.getString(R.string.settings_download_folder_unavailable))
                            }
                        }
                        .testTag("settings_download_folder"),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_download_wifi_only)) },
                    supportingContent = { Text(stringResource(R.string.settings_download_wifi_only_desc)) },
                    trailingContent = {
                        Switch(settings.downloads.wifiOnly, { viewModel.setDownloadsWifiOnly(it) }, Modifier.testTag("settings_download_wifi_only"))
                    },
                    modifier = Modifier.clickable { viewModel.setDownloadsWifiOnly(!settings.downloads.wifiOnly) },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_download_limit)) },
                    supportingContent = { Text(stringResource(R.string.settings_download_limit_desc)) },
                    trailingContent = {
                        Text(
                            if (settings.downloads.storageCapGb == 0) stringResource(R.string.settings_download_cap_off)
                            else stringResource(R.string.settings_download_cap_gb, settings.downloads.storageCapGb),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    modifier = Modifier.clickable { dialog = "downloadcap" }.testTag("settings_download_limit"),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_podcast_auto_download)) },
                    supportingContent = { Text(stringResource(R.string.settings_podcast_auto_download_desc)) },
                    trailingContent = {
                        Switch(
                            settings.downloads.autoDownloadPodcasts,
                            { viewModel.setDownloads(settings.downloads.copy(autoDownloadPodcasts = it)) },
                            Modifier.testTag("settings_podcast_auto"),
                        )
                    },
                    modifier = Modifier.clickable {
                        viewModel.setDownloads(settings.downloads.copy(autoDownloadPodcasts = !settings.downloads.autoDownloadPodcasts))
                    },
                )
            }
            item {
                var parallel by androidx.compose.runtime.remember(settings.downloads.maxParallel) {
                    androidx.compose.runtime.mutableFloatStateOf(settings.downloads.maxParallel.toFloat())
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.settings_download_parallel), style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(R.string.settings_download_parallel_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(parallel.toInt().toString(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    androidx.compose.material3.Slider(
                        value = parallel,
                        onValueChange = { parallel = kotlin.math.round(it) },
                        onValueChangeFinished = { viewModel.setDownloads(settings.downloads.copy(maxParallel = parallel.toInt())) },
                        valueRange = 1f..com.spotineil.core.model.DownloadSettings.MAX_PARALLEL.toFloat(),
                        steps = com.spotineil.core.model.DownloadSettings.MAX_PARALLEL - 2,
                        modifier = Modifier.testTag("download_parallel"),
                    )
                }
            }

            item { Header(stringResource(R.string.settings_video_downloads)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_video_quality)) },
                    supportingContent = { Text(stringResource(R.string.settings_video_quality_desc)) },
                    trailingContent = { Text(com.spotineil.core.ui.videoQualityName(settings.downloads.video.quality), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "videoquality" }.testTag("settings_video_quality"),
                )
            }
            item {
                val format = settings.downloads.video.format
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_video_format)) },
                    supportingContent = { Text(stringResource(com.spotineil.core.ui.videoFormatHint(format))) },
                    trailingContent = { Text(format.name.uppercase(), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "videoformat" }.testTag("settings_video_format"),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_download_ask)) },
                    supportingContent = { Text(stringResource(R.string.settings_video_ask_desc)) },
                    trailingContent = {
                        Switch(settings.downloads.video.ask, { viewModel.setDownloads(settings.downloads.copy(video = settings.downloads.video.copy(ask = it))) }, Modifier.testTag("settings_video_ask"))
                    },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_video_folder)) },
                    supportingContent = {
                        Text(settings.downloads.video.folderName ?: stringResource(R.string.settings_video_folder_default))
                    },
                    trailingContent = {
                        if (settings.downloads.video.folderUri != null) {
                            androidx.compose.material3.TextButton(onClick = { viewModel.setVideoFolder(settings.downloads, null) }) {
                                Text(stringResource(R.string.settings_download_folder_reset))
                            }
                        } else {
                            Text(stringResource(R.string.settings_download_folder_change), color = MaterialTheme.colorScheme.primary)
                        }
                    },
                    modifier = Modifier
                        .clickable {
                            try {
                                videoFolderLauncher.launch(null)
                            } catch (_: android.content.ActivityNotFoundException) {
                                onMessage(context.getString(R.string.settings_download_folder_unavailable))
                            }
                        }
                        .testTag("settings_video_folder"),
                )
            }

            item { Header(stringResource(R.string.settings_data)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_data_saver)) },
                    supportingContent = { Text(stringResource(R.string.settings_data_saver_desc)) },
                    trailingContent = { Switch(settings.dataSaver, viewModel::setDataSaver) },
                    modifier = Modifier.clickable { viewModel.setDataSaver(!settings.dataSaver) },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_clear_cache)) },
                    supportingContent = { Text(stringResource(R.string.settings_clear_cache_desc)) },
                    modifier = Modifier.clickable { viewModel.clearCache() },
                )
            }

            item { Header(stringResource(R.string.settings_backup_header)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_backup)) },
                    supportingContent = { Text(stringResource(R.string.settings_backup_desc)) },
                    modifier = Modifier.clickable { exportLauncher.launch("Spotineil-backup-${java.time.LocalDate.now()}.json") },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_restore)) },
                    supportingContent = { Text(stringResource(R.string.settings_restore_desc)) },
                    modifier = Modifier.clickable { restoreLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                )
            }

            item { Header(stringResource(R.string.settings_general)) }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_language)) },
                    supportingContent = { Text(stringResource(settings.language.label())) },
                    modifier = Modifier.clickable { dialog = "language" },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_share)) },
                    supportingContent = { Text(stringResource(R.string.settings_share_desc)) },
                    leadingContent = { Icon(Icons.Rounded.Share, null) },
                    modifier = Modifier.clickable { shareApp(context) },
                )
            }
            if (loggedIn) {
                item {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_logout), color = MaterialTheme.colorScheme.error) },
                        modifier = Modifier.clickable { dialog = "logout" },
                    )
                }
            }

            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_about)) },
                    supportingContent = { Text(stringResource(R.string.settings_about_desc)) },
                    leadingContent = { Icon(Icons.Rounded.Info, null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    modifier = Modifier.clickable(onClick = onAbout),
                )
            }
            item {
                Text(
                    stringResource(R.string.settings_attribution),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Button(onClick = { openSupportPage(context) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Favorite, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_support))
                    }
                    Text(
                        stringResource(R.string.settings_support_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
        }
    }

    when (dialog) {
        "theme" -> ChoiceDialog(
            title = stringResource(R.string.settings_theme),
            options = ThemeMode.entries.toList(),
            selected = settings.themeMode,
            label = { stringResource(it.label()) },
            swatch = { ThemeSwatch(it) },
            onSelect = { viewModel.setTheme(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "textsize" -> ChoiceDialog(
            title = stringResource(R.string.settings_text_size),
            options = com.spotineil.core.model.TextSize.entries.toList(),
            selected = settings.textSize,
            label = { stringResource(it.label()) },
            onSelect = { viewModel.setTextSize(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "font" -> ChoiceDialog(
            title = stringResource(R.string.settings_font),
            options = com.spotineil.core.model.AppFont.entries.toList(),
            selected = settings.font,
            label = { stringResource(it.label()) },
            swatch = { FontSwatch(it) },
            onSelect = { viewModel.setFont(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "textcolor" -> ChoiceDialog(
            title = stringResource(R.string.settings_text_color),
            options = com.spotineil.core.model.TextColor.entries.toList(),
            selected = settings.textColor,
            label = { stringResource(it.label()) },
            swatch = { TextColorSwatch(it) },
            onSelect = { viewModel.setTextColor(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "language" -> ChoiceDialog(
            title = stringResource(R.string.settings_language),
            options = AppLanguage.entries.toList(),
            selected = settings.language,
            label = { stringResource(it.label()) },
            onSelect = { viewModel.setLanguage(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "spotify" -> AlertDialog(
            containerColor = dialogContainer(),
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.settings_spotify)) },
            text = { Text(stringResource(R.string.settings_spotify_connected, spotifyName.orEmpty())) },
            confirmButton = { TextButton(onClick = { dialog = null; onSpotifyLibrary() }) { Text(stringResource(R.string.settings_spotify_open)) } },
            dismissButton = {
                TextButton(onClick = { dialog = null; viewModel.disconnectSpotify() }) {
                    Text(stringResource(R.string.settings_spotify_disconnect), color = MaterialTheme.colorScheme.error)
                }
            },
        )
        "speed" -> ChoiceDialog(
            title = stringResource(R.string.settings_podcast_speed),
            options = PODCAST_SPEEDS,
            selected = settings.audio.podcastSpeed,
            label = { speedLabel(it) },
            onSelect = { viewModel.setAudio(settings.audio.copy(podcastSpeed = it)); dialog = null },
            onDismiss = { dialog = null },
        )
        "dlformat" -> ChoiceDialog(
            title = stringResource(R.string.settings_download_format),
            options = com.spotineil.core.model.DownloadFormat.entries.toList(),
            selected = settings.downloads.format,
            label = { stringResource(com.spotineil.core.ui.songFormatName(it)) },
            hint = { stringResource(com.spotineil.core.ui.songFormatHint(it)) },
            onSelect = { viewModel.setDownloads(settings.downloads.copy(format = it)); dialog = null },
            onDismiss = { dialog = null },
        )
        "downloadcap" -> ChoiceDialog(
            title = stringResource(R.string.settings_download_limit),
            options = listOf(0, 2, 5, 10, 20),
            selected = settings.downloads.storageCapGb,
            label = {
                if (it == 0) stringResource(R.string.settings_download_cap_off)
                else stringResource(R.string.settings_download_cap_gb, it)
            },
            onSelect = { viewModel.setDownloads(settings.downloads.copy(storageCapGb = it)); dialog = null },
            onDismiss = { dialog = null },
        )
        "videoquality" -> ChoiceDialog(
            title = stringResource(R.string.settings_video_quality),
            options = com.spotineil.core.model.VideoDownloadSettings.QUALITIES,
            selected = settings.downloads.video.quality,
            label = { com.spotineil.core.ui.videoQualityName(it) },
            onSelect = {
                viewModel.setDownloads(settings.downloads.copy(video = settings.downloads.video.copy(quality = it)))
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "videoformat" -> ChoiceDialog(
            title = stringResource(R.string.settings_video_format),
            options = com.spotineil.core.model.VideoFileFormat.entries.toList(),
            selected = settings.downloads.video.format,
            label = { it.name.uppercase() },
            hint = { stringResource(com.spotineil.core.ui.videoFormatHint(it)) },
            onSelect = {
                viewModel.setDownloads(settings.downloads.copy(video = settings.downloads.video.copy(format = it)))
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "cover" -> com.spotineil.core.ui.CoverStyleSheet(
            previewImageUrl = null,
            onDismiss = { dialog = null },
            initialSection = com.spotineil.core.ui.CoverSheetSection.Style,
        )
        "covervisualizer" -> com.spotineil.core.ui.CoverStyleSheet(
            previewImageUrl = null,
            onDismiss = { dialog = null },
            initialSection = com.spotineil.core.ui.CoverSheetSection.Visualizer,
        )
        "transition" -> ChoiceDialog(
            title = stringResource(R.string.settings_transition),
            options = TransitionMode.entries.toList(),
            selected = settings.transition,
            label = { stringResource(it.label()) },
            hint = { stringResource(it.description()) },
            onSelect = { viewModel.setTransition(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "logout" -> AlertDialog(containerColor = dialogContainer(), 
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.settings_logout)) },
            text = { Text(stringResource(R.string.settings_logout_confirm)) },
            confirmButton = { TextButton(onClick = { dialog = null; viewModel.logout() }) { Text(stringResource(R.string.settings_logout)) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.settings_cancel)) } },
        )
    }
}

private fun ThemeMode.label() = when (this) {
    ThemeMode.System -> R.string.settings_theme_system
    ThemeMode.Light -> R.string.settings_theme_light
    ThemeMode.Dark -> R.string.settings_theme_dark
    ThemeMode.Amoled -> R.string.settings_theme_amoled
    ThemeMode.Glass -> R.string.settings_theme_glass
    ThemeMode.Midnight -> R.string.settings_theme_midnight
    ThemeMode.Sepia -> R.string.settings_theme_sepia
}

/** The background a theme paints: shown beside its name, so the choice is visible. */
private fun ThemeMode.previewBackground(): Brush = when (this) {
    ThemeMode.System -> Brush.linearGradient(listOf(Color(0xFFF2F2F2), Color(0xFF1E1E1E)))
    ThemeMode.Light -> SolidColor(Color(0xFFFAFAFA))
    ThemeMode.Dark -> SolidColor(Color(0xFF121212))
    ThemeMode.Amoled -> SolidColor(Color.Black)
    ThemeMode.Glass -> Brush.linearGradient(listOf(Color(0xFF0D1230), Color(0xFF1A1745), Color(0xFF0B2E3E)))
    ThemeMode.Midnight -> SolidColor(Color(0xFF0E1630))
    ThemeMode.Sepia -> SolidColor(Color(0xFFF4ECD8))
}

/** The colour of the text a theme draws. */
private fun ThemeMode.previewText(): Color = when (this) {
    ThemeMode.System -> Color(0xFF8A8A8A)
    ThemeMode.Light, ThemeMode.Sepia -> Color(0xFF121212)
    ThemeMode.Dark, ThemeMode.Amoled, ThemeMode.Glass, ThemeMode.Midnight -> Color.White
}

/** A round chip of the theme's background, with a dot of its text colour in the middle. */
@Composable
private fun ThemeSwatch(mode: ThemeMode) {
    Box(
        Modifier
            .padding(end = 12.dp)
            .size(24.dp)
            .clip(CircleShape)
            .background(mode.previewBackground())
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(mode.previewText()))
    }
}

/** "Aa" drawn in the font, so the choice is visible. */
@Composable
private fun FontSwatch(font: com.spotineil.core.model.AppFont) {
    Box(Modifier.padding(end = 12.dp).width(34.dp), contentAlignment = Alignment.Center) {
        Text("Aa", style = MaterialTheme.typography.titleMedium, fontFamily = appFontFamily(font))
    }
}

/** A round chip of the text colour. Default follows the theme, so it shows that colour. */
@Composable
private fun TextColorSwatch(color: com.spotineil.core.model.TextColor) {
    val shown = color.argb?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurface
    Box(
        Modifier
            .padding(end = 12.dp)
            .size(24.dp)
            .clip(CircleShape)
            .background(shown)
            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
    )
}

private fun com.spotineil.core.model.TextSize.label() = when (this) {
    com.spotineil.core.model.TextSize.Small -> R.string.settings_text_small
    com.spotineil.core.model.TextSize.Normal -> R.string.settings_text_normal
    com.spotineil.core.model.TextSize.Large -> R.string.settings_text_large
    com.spotineil.core.model.TextSize.Larger -> R.string.settings_text_larger
}

private fun com.spotineil.core.model.AppFont.label() = when (this) {
    com.spotineil.core.model.AppFont.Manrope -> R.string.settings_font_manrope
    com.spotineil.core.model.AppFont.Sans -> R.string.settings_font_sans
    com.spotineil.core.model.AppFont.Serif -> R.string.settings_font_serif
    com.spotineil.core.model.AppFont.Monospace -> R.string.settings_font_mono
    com.spotineil.core.model.AppFont.Cursive -> R.string.settings_font_cursive
}

private fun com.spotineil.core.model.TextColor.label() = when (this) {
    com.spotineil.core.model.TextColor.Default -> R.string.settings_text_color_default
    com.spotineil.core.model.TextColor.White -> R.string.settings_text_color_white
    com.spotineil.core.model.TextColor.Cream -> R.string.settings_text_color_cream
    com.spotineil.core.model.TextColor.Grey -> R.string.settings_text_color_grey
    com.spotineil.core.model.TextColor.Black -> R.string.settings_text_color_black
    com.spotineil.core.model.TextColor.Mint -> R.string.settings_text_color_mint
    com.spotineil.core.model.TextColor.Sky -> R.string.settings_text_color_sky
    com.spotineil.core.model.TextColor.Lavender -> R.string.settings_text_color_lavender
    com.spotineil.core.model.TextColor.Gold -> R.string.settings_text_color_gold
    com.spotineil.core.model.TextColor.Rose -> R.string.settings_text_color_rose
}

private fun AppLanguage.label() = when (this) {
    AppLanguage.System -> R.string.settings_language_system
    AppLanguage.English -> R.string.settings_language_en
    AppLanguage.Spanish -> R.string.settings_language_es
    AppLanguage.Tagalog -> R.string.settings_language_fil
}

private fun TransitionMode.label() = when (this) {
    TransitionMode.Off -> R.string.settings_transition_off
    TransitionMode.Crossfade -> R.string.settings_transition_crossfade
    TransitionMode.AutoMix -> R.string.settings_transition_automix
}

private fun TransitionMode.description() = when (this) {
    TransitionMode.Off -> R.string.settings_transition_off_desc
    TransitionMode.Crossfade -> R.string.settings_transition_crossfade_desc
    TransitionMode.AutoMix -> R.string.settings_transition_automix_desc
}

@Composable
internal fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp),
    )
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    hint: (@Composable (T) -> String)? = null,
    swatch: (@Composable (T) -> Unit)? = null,
) {
    AlertDialog(containerColor = dialogContainer(), 
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onSelect(option) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == selected, onClick = { onSelect(option) })
                        if (swatch != null) Box(contentAlignment = Alignment.Center) { swatch(option) }
                        Column {
                            Text(label(option))
                            if (hint != null) {
                                Text(hint(option), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_close)) } },
    )
}

/** One credit: what it is, what Spotineil uses it for, and under which license / terms. */
private class Credit(val name: String, val usedFor: String, val license: String)

/** Its license asks for this whole text to come with the app. */
private const val CONCENTUS_LICENSE = """BSD 3-Clause License

Copyright (c) by various holding parties, including (but not limited to): Skype Limited, Xiph.Org Foundation, CSIRO, Microsoft Corporation, Jean-Marc Valin, Gregory Maxwell, Mark Borgerding, Timothy B. Terriberry, Logan Stromberg. All rights are reserved by their respective holders.

Redistribution and use in source and binary forms, with or without modification, are permitted provided that the following conditions are met:

• Redistributions of source code must retain the above copyright notice, this list of conditions and the following disclaimer.

• Redistributions in binary form must reproduce the above copyright notice, this list of conditions and the following disclaimer in the documentation and/or other materials provided with the distribution.

• Neither the name of Internet Society, IETF or IETF Trust, nor the names of specific contributors, may be used to endorse or promote products derived from this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE."""

private val libraryCredits = listOf(
    Credit("Spotineil", "This app: free software, you can share and change it", "GNU GPL v3.0 · the full text is in the LICENSE file of the source code"),
    Credit("InnerTube X (MetrolistGroup)", "Search, charts and streams of the music catalog", "GNU GPL v3.0 · github.com/MetrolistGroup/innertubex"),
    Credit("Jetpack Compose, Material 3, Navigation", "The app's screens and navigation", "Apache License 2.0"),
    Credit("AndroidX Core, AppCompat, Activity, Lifecycle, Splash Screen", "App foundations", "Apache License 2.0"),
    Credit("Media3 (ExoPlayer, MediaSession)", "Audio playback, notification and lock-screen controls", "Apache License 2.0"),
    Credit("Jetpack Glance", "Home screen widgets", "Apache License 2.0"),
    Credit("Room, Paging, DataStore", "On-device storage: history, likes and settings", "Apache License 2.0"),
    Credit("Palette", "Colors taken from the cover art", "Apache License 2.0"),
    Credit("Kotlin, kotlinx.coroutines, kotlinx.serialization", "Language and background work", "Apache License 2.0"),
    Credit("Dagger / Hilt", "Dependency injection", "Apache License 2.0"),
    Credit("Ktor Client", "Network requests of the music catalog", "Apache License 2.0"),
    Credit("OkHttp, Retrofit", "Network requests", "Apache License 2.0"),
    Credit("Coil", "Loading images", "Apache License 2.0"),
    Credit("Gson", "Reading data", "Apache License 2.0"),
    Credit("Tink", "Encrypting data stored on the device", "Apache License 2.0"),
    Credit("AppAuth for Android", "Sign-in with Spotify (optional)", "Apache License 2.0"),
    Credit("Spotify Android SDK (App Remote)", "Controlling the Spotify app (optional)", "Spotify Developer Terms"),
    Credit("Reorderable (sh.calvin.reorderable)", "Drag to reorder the queue", "Apache License 2.0"),
    Credit("ONNX Runtime", "Runs the karaoke voice model on the phone", "MIT License"),
    Credit("Spleeter by Deezer (ONNX conversion by sherpa-onnx)", "The AI model that finds the voice in a song for karaoke \"vocals off\"", "MIT License (model), Apache License 2.0 (conversion)"),
    Credit("jump3r (LAME MP3 encoder for Java)", "Saving downloads as MP3", "GNU LGPL 2.1 or later"),
    Credit("Concentus (Opus decoder for Java)", "Lining up music videos with their songs", CONCENTUS_LICENSE),
    Credit("Manrope typeface", "The app's font", "SIL Open Font License 1.1"),
)

private val serviceCredits = listOf(
    Credit("YouTube Music", "Songs, artwork and charts", "Content belongs to its artists, labels and rights holders"),
    Credit("Google Translate", "Translated lyrics (only when you turn it on)", "Google Terms of Service"),
    Credit("LRCLIB", "Song lyrics", "lrclib.net · community lyrics database"),
    Credit("Spotify (optional)", "Your private playlists and Liked Songs, when you connect your account. Songs play from YouTube Music", "Spotify web player (unofficial) · Spotify terms"),
    Credit("Last.fm", "Similar artists for radio and Play similar", "Last.fm API Terms of Use"),
    Credit("Audius", "Independent artists' music", "Audius API terms"),
    Credit("Jamendo", "Free music by independent artists", "Creative Commons licenses chosen by each artist"),
    Credit("ccMixter", "Remixes and samples", "Creative Commons licenses chosen by each artist"),
    Credit("Internet Archive", "Live concerts and free albums", "Each item's own license, see archive.org"),
    Credit("Radio Browser", "Live radio stations", "radio-browser.info · community database"),
    Credit("Apple Podcasts directory (iTunes Search)", "Finding podcasts and their charts", "Apple Terms of Use. Episodes come from each show's own feed"),
    Credit("Apple Music (iTunes Search and music.apple.com)", "Animated album artwork, when an album has one", "Apple Terms of Use. Only while Animated artwork is on"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_licenses)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 24.dp),
        ) {
            item { Header(stringResource(R.string.settings_licenses_libraries)) }
            items(libraryCredits, key = { it.name }) { CreditRow(it) }
            item { Header(stringResource(R.string.settings_licenses_services)) }
            items(serviceCredits, key = { it.name }) { CreditRow(it) }
            item {
                Text(
                    stringResource(R.string.settings_licenses_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun CreditRow(credit: Credit) {
    Column {
        ListItem(
            headlineContent = { Text(credit.name) },
            supportingContent = {
                Column {
                    Text(credit.usedFor)
                    Text(credit.license, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
        HorizontalDivider()
    }
}

private const val SUPPORT_URL = "https://vincentos.vercel.app/#/wallet"

/** Opens the developer's support page in the browser. */
private fun openSupportPage(context: Context) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SUPPORT_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No browser installed: nothing more to do.
    }
}

private const val SOURCE_URL = "https://github.com/freshmens12/Spotineil"
private const val APP_PAGE_URL = "https://github.com/freshmens12/Spotineil/releases/latest"

/** About: the version, a link to the source code, and the open-source licenses. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onLicenses: () -> Unit,
    onDiagnostics: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val settings by viewModel.state.collectAsStateWithLifecycle()
    // Diagnostics stays out of the way until someone taps the version five times.
    var versionTaps by remember { mutableStateOf(0) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_about)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 24.dp),
        ) {
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_licenses)) },
                    supportingContent = { Text(stringResource(R.string.settings_licenses_desc)) },
                    leadingContent = { Icon(Icons.Rounded.Description, null) },
                    modifier = Modifier.clickable(onClick = onLicenses),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_source_code)) },
                    supportingContent = { Text(stringResource(R.string.settings_source_code_desc)) },
                    leadingContent = { Icon(Icons.Rounded.Code, null) },
                    modifier = Modifier.clickable { openUrl(context, SOURCE_URL) },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_version)) },
                    supportingContent = { Text(viewModel.appVersion) },
                    leadingContent = { Icon(Icons.Rounded.Info, null) },
                    modifier = Modifier
                        .clickable {
                            versionTaps++
                            if (versionTaps >= 5) {
                                versionTaps = 0
                                onDiagnostics()
                            }
                        }
                        .testTag("settings_version"),
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_crash_logs)) },
                    supportingContent = { Text(stringResource(R.string.settings_crash_logs_desc)) },
                    trailingContent = { Switch(settings.crashLogsEnabled, { viewModel.setCrashLogs(it) }) },
                    modifier = Modifier
                        .clickable { viewModel.setCrashLogs(!settings.crashLogsEnabled) }
                        .testTag("settings_crash_logs_about"),
                )
            }
        }
    }
}

private fun openUrl(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No browser installed: nothing more to do.
    }
}

/** Opens Android's share sheet so the app's page can be sent through any app that accepts text. */
private fun shareApp(context: Context) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.settings_share_subject))
        putExtra(Intent.EXTRA_TEXT, context.getString(R.string.settings_share_text, APP_PAGE_URL))
    }
    try {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.settings_share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // Nothing can receive shared text.
    }
}

private val PODCAST_SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

private fun speedLabel(speed: Float): String =
    (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString().trimEnd('0')) + "×"

private fun com.spotineil.core.model.EqPreset.label() = when (this) {
    com.spotineil.core.model.EqPreset.Flat -> R.string.eq_flat
    com.spotineil.core.model.EqPreset.BassBoost -> R.string.eq_bass
    com.spotineil.core.model.EqPreset.Vocal -> R.string.eq_vocal
    com.spotineil.core.model.EqPreset.Rock -> R.string.eq_rock
    com.spotineil.core.model.EqPreset.Pop -> R.string.eq_pop
    com.spotineil.core.model.EqPreset.Treble -> R.string.eq_treble
    com.spotineil.core.model.EqPreset.Custom -> R.string.eq_custom
}

private fun bandLabel(hz: Int): String = if (hz >= 1000) {
    val k = hz / 1000.0
    (if (k % 1.0 == 0.0) k.toInt().toString() else k.toString()) + " kHz"
} else {
    "$hz Hz"
}

/** Settings → Equalizer: on/off, a preset, or your own 5 bands. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val settings by viewModel.state.collectAsStateWithLifecycle()
    val presets by viewModel.eqPresets.collectAsStateWithLifecycle()
    val audio = settings.audio
    var naming by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(viewModel::exportEqPresets) }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(viewModel::importEqPresets) }
    if (naming) {
        AlertDialog(
            onDismissRequest = { naming = false },
            title = { Text(stringResource(R.string.eq_save_current)) },
            text = {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.eq_preset_name)) },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.saveEqPreset(draftName); naming = false },
                    enabled = draftName.isNotBlank(),
                ) { Text(stringResource(R.string.eq_save)) }
            },
            dismissButton = { TextButton(onClick = { naming = false }) { Text(stringResource(R.string.eq_cancel)) } },
        )
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_equalizer)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null) } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 24.dp),
        ) {
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.eq_use)) },
                    supportingContent = { Text(stringResource(R.string.eq_desc)) },
                    trailingContent = { Switch(audio.eqEnabled, { viewModel.setAudio(audio.copy(eqEnabled = it)) }) },
                    modifier = Modifier.clickable { viewModel.setAudio(audio.copy(eqEnabled = !audio.eqEnabled)) },
                )
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(com.spotineil.core.model.EqPreset.entries.toList(), key = { it.name }) { preset ->
                        androidx.compose.material3.FilterChip(
                            selected = audio.eqPreset == preset,
                            onClick = { viewModel.setAudio(audio.copy(eqEnabled = true, eqPreset = preset)) },
                            label = { Text(stringResource(preset.label())) },
                        )
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.eq_saved), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { draftName = ""; naming = true }) { Text(stringResource(R.string.eq_save_current)) }
                }
            }
            if (presets.isNotEmpty()) {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(presets, key = { it.name }) { preset ->
                            InputChip(
                                selected = false,
                                onClick = {
                                    viewModel.setAudio(
                                        audio.copy(
                                            eqEnabled = true,
                                            eqPreset = com.spotineil.core.model.EqPreset.Custom,
                                            eqCustom = preset.gains,
                                        ),
                                    )
                                },
                                label = { Text(preset.name, maxLines = 1) },
                                trailingIcon = {
                                    Icon(
                                        Icons.Rounded.Close,
                                        stringResource(R.string.eq_delete_preset),
                                        Modifier.size(16.dp).clickable { viewModel.deleteEqPreset(preset.name) },
                                    )
                                },
                            )
                        }
                    }
                }
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.eq_export)) },
                    supportingContent = { Text(stringResource(R.string.eq_export_desc)) },
                    modifier = Modifier.clickable { exportLauncher.launch("spotineil-eq-presets.json") },
                )
            }
            item {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.eq_import)) },
                    supportingContent = { Text(stringResource(R.string.eq_import_desc)) },
                    modifier = Modifier.clickable {
                        importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                    },
                )
            }
            items(com.spotineil.core.model.EQ_BANDS_HZ.size) { band ->
                val gain = audio.gains[band]
                Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Row {
                        Text(bandLabel(com.spotineil.core.model.EQ_BANDS_HZ[band]), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text((if (gain > 0) "+" else "") + "$gain dB", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    androidx.compose.material3.Slider(
                        value = gain.toFloat(),
                        onValueChange = { v ->
                            // Moving a band switches to "Custom", starting from the gains in use.
                            val custom = audio.gains.toMutableList().also { it[band] = kotlin.math.round(v).toInt() }
                            viewModel.setAudio(audio.copy(eqEnabled = true, eqPreset = com.spotineil.core.model.EqPreset.Custom, eqCustom = custom))
                        },
                        valueRange = -10f..10f,
                        steps = 19,
                    )
                }
            }
            item {
                Text(
                    stringResource(R.string.eq_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}
