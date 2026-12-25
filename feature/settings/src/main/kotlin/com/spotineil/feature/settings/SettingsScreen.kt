package com.spotineil.feature.settings

import com.spotineil.core.designsystem.component.MessageState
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.lifecycle.Lifecycle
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
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Download
import kotlinx.serialization.Serializable
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Serializable data object SettingsRoute
@Serializable data object LicensesRoute
@Serializable data object AboutRoute

/** Not advertised anywhere: opened by tapping the version five times in About. */
@Serializable data object DiagnosticsRoute
@Serializable data object EqualizerRoute

/**
 * True while a screen transition is still playing, or the current screen is not settled yet.
 * Navigation during a transition is what leaves the NavHost empty (only the bottom bar
 * drawn) until a tab is tapped; `visibleEntries` holds both screens until it ends.
 */
private val NavController.isTransitioning: Boolean
    get() = visibleEntries.value.size > 1 ||
        currentBackStackEntry?.lifecycle?.currentState != Lifecycle.State.RESUMED

fun NavController.navigateToSettings() {
    // A tap that lands while a screen is still fading in or out (for example right after
    // Back) must not navigate: Navigation Compose can leave the NavHost blank.
    if (isTransitioning) return
    navigate(SettingsRoute) { launchSingleTop = true }
}

/** Goes back only from a settled screen, for the same reason as [navigateToSettings]. */
private fun NavController.popBackWhenSettled() {
    if (!isTransitioning) popBackStack()
}

/** Opens a screen only from a settled screen, for the same reason as [navigateToSettings]. */
private fun <T : Any> NavController.navigateWhenSettled(route: T) {
    if (!isTransitioning) navigate(route) { launchSingleTop = true }
}

fun NavGraphBuilder.settingsScreens(
    navController: NavController,
    onMessage: (String) -> Unit,
    onSpotifyConnect: () -> Unit,
    onSpotifyLibrary: () -> Unit,
    onOpenTimeline: () -> Unit = {},
) {
    composable<SettingsRoute> {
        SettingsRoute(onBack = { navController.popBackWhenSettled() }, onAbout = { navController.navigateWhenSettled(AboutRoute) }, onEqualizer = { navController.navigateWhenSettled(EqualizerRoute) }, onStorage = { navController.navigateWhenSettled(DownloadsStorageRoute) }, onSpotifyConnect = onSpotifyConnect, onSpotifyLibrary = onSpotifyLibrary, onMessage = onMessage, onOpenTimeline = onOpenTimeline)
    }
    composable<LicensesRoute> { LicensesScreen(onBack = { navController.popBackWhenSettled() }) }
    composable<AboutRoute> {
        AboutScreen(
            onBack = { navController.popBackWhenSettled() },
            onLicenses = { navController.navigateWhenSettled(LicensesRoute) },
            onDiagnostics = { navController.navigateWhenSettled(DiagnosticsRoute) },
        )
    }
    composable<DiagnosticsRoute> { DiagnosticsScreen(onBack = { navController.popBackWhenSettled() }) }
    composable<EqualizerRoute> { EqualizerScreen(onBack = { navController.popBackWhenSettled() }) }
    composable<DownloadsStorageRoute> { DownloadsStorageScreen(onBack = { navController.popBackWhenSettled() }) }
}

/**
 * Settings is organized like a phone's Settings app: the root page lists categories (plus the
 * account card and the support footer), and each category opens its own page with its rows.
 * Search ignores the page and shows every category's rows under their headers.
 */
private enum class SettingsPage {
    Root, Account, Appearance, Playback, Downloads, Listening, Library, Data, General,
}

private fun SettingsPage.titleRes() = when (this) {
    SettingsPage.Root -> R.string.settings_title
    SettingsPage.Account -> R.string.settings_account
    SettingsPage.Appearance -> R.string.settings_appearance
    SettingsPage.Playback -> R.string.settings_playback
    SettingsPage.Downloads -> R.string.settings_downloads
    SettingsPage.Listening -> R.string.settings_listening
    SettingsPage.Library -> R.string.settings_library
    SettingsPage.Data -> R.string.settings_data
    SettingsPage.General -> R.string.settings_general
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
    onOpenTimeline: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.state.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val loadFailed by viewModel.loadFailed.collectAsStateWithLifecycle()
    val loggedIn by viewModel.isLoggedIn.collectAsStateWithLifecycle()
    val spotifyConnected by viewModel.spotifyConnected.collectAsStateWithLifecycle()
    val spotifyName by viewModel.spotifyName.collectAsStateWithLifecycle()
    val summary by viewModel.storageSummary.collectAsStateWithLifecycle()
    val savedSkips by viewModel.savedSkipSegments.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    // Search lives in the top bar: the icon turns the title into a field, and every row below
    // is matched against its own title and description in the current language.
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val search = searchQuery.trim()
    val searching = search.isNotEmpty()
    val keyboard = LocalSoftwareKeyboardController.current
    fun closeSearch() {
        searchOpen = false
        searchQuery = ""
        keyboard?.hide()
    }
    BackHandler(enabled = searchOpen) { closeSearch() }
    // Which settings page is showing (root lists the categories). Back goes page → root → out.
    var pageName by rememberSaveable { mutableStateOf(SettingsPage.Root.name) }
    val page = runCatching { SettingsPage.valueOf(pageName) }.getOrDefault(SettingsPage.Root)
    BackHandler(enabled = !searchOpen && page != SettingsPage.Root) { pageName = SettingsPage.Root.name }
    val clearedMsg = stringResource(R.string.settings_cache_cleared)
    val context = LocalContext.current
    var shown = 0
    // While searching, a category's header waits here until its first matching row, so
    // categories with no match show no empty header.
    var pendingHeader: Int? = null
    fun LazyListScope.settingItem(vararg keywords: Int, content: @Composable () -> Unit) {
        if (!searching || keywords.any { context.getString(it).contains(search, ignoreCase = true) }) {
            shown++
            pendingHeader?.let { header -> item { Header(stringResource(header)) } }
            pendingHeader = null
            item { content() }
        }
    }
    /** One category's rows: shown on its page, and (under its header) in search results. */
    fun LazyListScope.settingsSection(pageId: SettingsPage, headerRes: Int, block: LazyListScope.() -> Unit) {
        if (searching || page == pageId) {
            pendingHeader = if (searching) headerRes else null
            block()
            pendingHeader = null
        }
    }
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
    // Settings → Data → Automatic backup: pick the file the scheduled backup writes to.
    val autoBackupLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(viewModel::setAutoBackupFile) }
    // Settings → Appearance → Background: Android's picture and video pickers.
    val backgroundPictureLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { keepBackground(context, it, isVideo = false, viewModel) } }
    val backgroundVideoLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let { keepBackground(context, it, isVideo = true, viewModel) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searchOpen) {
                        val focusRequester = remember { FocusRequester() }
                        LaunchedEffect(Unit) { focusRequester.requestFocus() }
                        TextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .testTag("settings_search"),
                            placeholder = { Text(stringResource(R.string.settings_search)) },
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, stringResource(R.string.settings_search_close))
                                    }
                                }
                            },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                        )
                    } else {
                        Text(stringResource(page.titleRes()))
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (searchOpen) closeSearch()
                            else if (page != SettingsPage.Root) pageName = SettingsPage.Root.name
                            else onBack()
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, null)
                    }
                },
                actions = {
                    if (!searchOpen && page == SettingsPage.Root) {
                        IconButton(onClick = { searchOpen = true }) {
                            Icon(Icons.Rounded.Search, stringResource(R.string.settings_search))
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current + 24.dp),
        ) {
            // Never draw an empty page: a loading state shows until the saved settings are read,
            // and an error with a retry shows if the read failed. The top bar keeps Back working.
            if (loadFailed) {
                item(key = "settings_load_failed") {
                    MessageState(
                        icon = Icons.Rounded.ErrorOutline,
                        title = stringResource(R.string.settings_load_failed),
                        body = null,
                        actionLabel = stringResource(R.string.settings_retry),
                        onAction = viewModel::retryLoad,
                    )
                }
            } else if (!loaded) {
                item(key = "settings_loading") {
                    Column(
                        Modifier.fillMaxWidth().padding(top = 96.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(36.dp), strokeWidth = 3.dp)
                        Text(
                            stringResource(R.string.settings_loading),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
            shown = 0
            // Root page: the account card, then one row per category. Tapping a row opens its page.
            if (page == SettingsPage.Root && !searching) {
                item { PanelAccountRow(onMessage) }
                item {
                    CategoryRow(Icons.Rounded.Person, stringResource(R.string.settings_account), stringResource(R.string.settings_cat_account_desc)) {
                        pageName = SettingsPage.Account.name
                    }
                }
                item {
                    CategoryRow(Icons.Rounded.Palette, stringResource(R.string.settings_appearance), stringResource(settings.themeMode.label())) {
                        pageName = SettingsPage.Appearance.name
                    }
                }
                item {
                    CategoryRow(Icons.Rounded.MusicNote, stringResource(R.string.settings_playback), stringResource(settings.transition.label())) {
                        pageName = SettingsPage.Playback.name
                    }
                }
                item {
                    CategoryRow(
                        Icons.Rounded.Download,
                        stringResource(R.string.settings_downloads),
                        stringResource(R.string.settings_storage_total) + ": " + Formatter.formatShortFileSize(context, summary.totalBytes),
                    ) {
                        pageName = SettingsPage.Downloads.name
                    }
                }
                item {
                    CategoryRow(Icons.Rounded.Timeline, stringResource(R.string.settings_listening), stringResource(R.string.settings_cat_listening_desc)) {
                        pageName = SettingsPage.Listening.name
                    }
                }
                item {
                    CategoryRow(Icons.Rounded.LibraryMusic, stringResource(R.string.settings_library), stringResource(R.string.settings_cat_library_desc)) {
                        pageName = SettingsPage.Library.name
                    }
                }
                item {
                    CategoryRow(Icons.Rounded.Storage, stringResource(R.string.settings_data), stringResource(R.string.settings_cat_data_desc)) {
                        pageName = SettingsPage.Data.name
                    }
                }
                item {
                    CategoryRow(Icons.Rounded.Tune, stringResource(R.string.settings_general), stringResource(settings.language.label())) {
                        pageName = SettingsPage.General.name
                    }
                }
            }
            settingsSection(SettingsPage.Account, R.string.settings_account) {
            settingItem(R.string.settings_account, R.string.settings_google_sign_in, R.string.settings_google_desc) {
                PanelAccountRow(onMessage)
            }
            settingItem(
                R.string.settings_spotify,
                R.string.settings_spotify_connected,
                R.string.settings_spotify_desc,
            ) {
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
            }
            settingsSection(SettingsPage.Appearance, R.string.settings_appearance) {
            settingItem(R.string.settings_theme) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_theme)) },
                    supportingContent = { Text(stringResource(settings.themeMode.label())) },
                    modifier = Modifier.clickable { dialog = "theme" },
                )
            }
            settingItem(R.string.settings_background, R.string.settings_background_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_background)) },
                    supportingContent = {
                        Text(
                            when {
                                settings.backgroundUri == null -> stringResource(R.string.settings_background_theme)
                                settings.backgroundIsVideo -> stringResource(R.string.settings_background_video)
                                else -> stringResource(R.string.settings_background_picture)
                            },
                        )
                    },
                    leadingContent = { Icon(Icons.Rounded.Wallpaper, null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    modifier = Modifier.clickable { dialog = "background" }.testTag("settings_background"),
                )
            }
            settingItem(R.string.settings_reduce_motion, R.string.settings_reduce_motion_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_reduce_motion)) },
                    supportingContent = { Text(stringResource(R.string.settings_reduce_motion_desc)) },
                    trailingContent = { Switch(settings.reduceMotion, viewModel::setReduceMotion) },
                    modifier = Modifier.clickable { viewModel.setReduceMotion(!settings.reduceMotion) }.testTag("settings_reduce_motion"),
                )
            }
            settingItem(R.string.settings_accent, R.string.settings_theme) {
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

            settingItem(R.string.settings_text_size, R.string.settings_text_size_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_text_size)) },
                    supportingContent = { Text(stringResource(R.string.settings_text_size_desc)) },
                    trailingContent = { Text(stringResource(settings.textSize.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "textsize" }.testTag("settings_text_size"),
                )
            }
            settingItem(R.string.settings_font) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_font)) },
                    supportingContent = { Text(stringResource(settings.font.label())) },
                    modifier = Modifier.clickable { dialog = "font" }.testTag("settings_font"),
                )
            }
            settingItem(R.string.settings_text_color, R.string.settings_text_color_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_text_color)) },
                    supportingContent = { Text(stringResource(R.string.settings_text_color_desc)) },
                    trailingContent = { Text(stringResource(settings.textColor.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "textcolor" }.testTag("settings_text_color"),
                )
            }

            // Wallpaper colours are an Android 12 feature: on 10 and 11 the switch would do nothing.
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                settingItem(R.string.settings_use_system_colors, R.string.settings_use_system_colors_desc) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_use_system_colors)) },
                        supportingContent = { Text(stringResource(R.string.settings_use_system_colors_desc)) },
                        trailingContent = { Switch(settings.useSystemColors, viewModel::setUseSystemColors) },
                        modifier = Modifier.clickable { viewModel.setUseSystemColors(!settings.useSystemColors) }.testTag("settings_use_system_colors"),
                    )
                }
            }
            settingItem(com.spotineil.core.ui.R.string.ui_cover_style) {
                ListItem(
                    headlineContent = { Text(stringResource(com.spotineil.core.ui.R.string.ui_cover_style)) },
                    supportingContent = { Text(stringResource(settings.coverStyle.descriptionRes())) },
                    trailingContent = { Text(stringResource(settings.coverStyle.labelRes()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "cover" }.testTag("settings_cover_style"),
                )
            }
            settingItem(com.spotineil.core.ui.R.string.ui_visualizer, R.string.settings_cover_visualizer_desc) {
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
            // The same stored choice as picking Immersive in the cover sheet or on the cover.
            settingItem(R.string.settings_immersive_cover, R.string.settings_immersive_cover_desc) {
                val immersiveOn = settings.coverStyle == com.spotineil.core.model.CoverStyle.Immersive
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_immersive_cover)) },
                    supportingContent = { Text(stringResource(R.string.settings_immersive_cover_desc)) },
                    trailingContent = { Switch(immersiveOn, viewModel::setImmersiveCover) },
                    modifier = Modifier.clickable { viewModel.setImmersiveCover(!immersiveOn) }.testTag("settings_immersive_cover"),
                )
            }
            settingItem(R.string.settings_animated_artwork, R.string.settings_animated_artwork_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_animated_artwork)) },
                    supportingContent = { Text(stringResource(R.string.settings_animated_artwork_desc)) },
                    trailingContent = { Switch(settings.animatedArtwork, viewModel::setAnimatedArtwork) },
                    modifier = Modifier.clickable { viewModel.setAnimatedArtwork(!settings.animatedArtwork) }.testTag("settings_animated_artwork"),
                )
            }

            if (!searching) item { Header(stringResource(R.string.settings_lyrics_header)) }
            settingItem(R.string.settings_lyrics_header) {
                LyricsAppearancePreview(settings.lyricsAppearance)
            }
            settingItem(R.string.settings_lyrics_highlight) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lyrics_highlight)) },
                    trailingContent = { Text(stringResource(settings.lyricsAppearance.highlight.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "lyrichighlight" }.testTag("settings_lyrics_highlight"),
                )
            }
            settingItem(R.string.settings_lyrics_animation) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lyrics_animation)) },
                    trailingContent = { Text(stringResource(settings.lyricsAppearance.animation.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "lyricanimation" }.testTag("settings_lyrics_animation"),
                )
            }
            settingItem(R.string.settings_lyrics_background) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lyrics_background)) },
                    trailingContent = { Text(stringResource(settings.lyricsAppearance.background.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "lyricbackground" }.testTag("settings_lyrics_background"),
                )
            }
            settingItem(R.string.settings_lyrics_shade) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lyrics_shade)) },
                    trailingContent = { Text(stringResource(settings.lyricsAppearance.shade.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "lyricshade" }.testTag("settings_lyrics_shade"),
                )
            }
            settingItem(R.string.settings_lyrics_layout) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lyrics_layout)) },
                    trailingContent = { Text(stringResource(settings.lyricsAppearance.layout.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "lyriclayout" }.testTag("settings_lyrics_layout"),
                )
            }
            settingItem(R.string.settings_lyrics_font) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lyrics_font)) },
                    trailingContent = {
                        Text(
                            stringResource(settings.lyricsAppearance.font?.label() ?: R.string.settings_lyrics_font_follow),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    modifier = Modifier.clickable { dialog = "lyricfont" }.testTag("settings_lyrics_font"),
                )
            }
            settingItem(R.string.settings_lyrics_font_size) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lyrics_font_size)) },
                    trailingContent = {
                        Text(
                            stringResource(R.string.settings_lyrics_font_size_value, (settings.lyricsAppearance.fontScale * 100).toInt()),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    modifier = Modifier.clickable { dialog = "lyricfontsize" }.testTag("settings_lyrics_font_size"),
                )
            }
            settingItem(R.string.settings_lyrics_weight) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lyrics_weight)) },
                    trailingContent = { Text(stringResource(settings.lyricsAppearance.weight.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "lyricweight" }.testTag("settings_lyrics_weight"),
                )
            }
            settingItem(R.string.settings_lyrics_active_color) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lyrics_active_color)) },
                    trailingContent = { Text(stringResource(settings.lyricsAppearance.activeColor.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "lyricsactive" }.testTag("settings_lyrics_active_color"),
                )
            }
            settingItem(R.string.settings_lyrics_inactive_color) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lyrics_inactive_color)) },
                    trailingContent = { Text(stringResource(settings.lyricsAppearance.inactiveColor.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "lyricsinactive" }.testTag("settings_lyrics_inactive_color"),
                )
            }
            settingItem(R.string.settings_lyrics_reset) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lyrics_reset), color = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable { dialog = "lyricsreset" }.testTag("settings_lyrics_reset"),
                )
            }

            }
            settingsSection(SettingsPage.Playback, R.string.settings_playback) {
            settingItem(R.string.settings_lock_screen_lyrics, R.string.settings_lock_screen_lyrics_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_lock_screen_lyrics)) },
                    supportingContent = { Text(stringResource(R.string.settings_lock_screen_lyrics_desc)) },
                    trailingContent = { Switch(settings.lockScreenLyrics, viewModel::setLockScreenLyrics) },
                    modifier = Modifier.clickable { viewModel.setLockScreenLyrics(!settings.lockScreenLyrics) }.testTag("settings_lock_screen_lyrics"),
                )
            }
            settingItem(R.string.settings_transition) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_transition)) },
                    supportingContent = { Text(stringResource(settings.transition.description())) },
                    trailingContent = { Text(stringResource(settings.transition.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "transition" },
                )
            }
            settingItem(R.string.settings_player_display, R.string.settings_player_display_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_player_display)) },
                    supportingContent = { Text(stringResource(R.string.settings_player_display_desc)) },
                    trailingContent = { Text(stringResource(settings.miniPlayerDisplay.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "playerdisplay" }.testTag("settings_player_display"),
                )
            }
            settingItem(R.string.settings_show_cover_at_top, R.string.settings_show_cover_at_top_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_show_cover_at_top)) },
                    supportingContent = { Text(stringResource(R.string.settings_show_cover_at_top_desc)) },
                    trailingContent = { Switch(settings.showCoverAtTopOnScroll, viewModel::setShowCoverAtTopOnScroll) },
                    modifier = Modifier.clickable { viewModel.setShowCoverAtTopOnScroll(!settings.showCoverAtTopOnScroll) }.testTag("settings_show_cover_at_top"),
                )
            }
            settingItem(R.string.settings_hearing_cap, R.string.settings_hearing_cap_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_hearing_cap)) },
                    supportingContent = { Text(stringResource(R.string.settings_hearing_cap_desc)) },
                    trailingContent = {
                        Text(
                            if (settings.hearingCapPercent >= 100) stringResource(R.string.settings_hearing_cap_off)
                            else stringResource(R.string.settings_hearing_cap_percent, settings.hearingCapPercent),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    modifier = Modifier.clickable { dialog = "hearingcap" }.testTag("settings_hearing_cap"),
                )
            }
            settingItem(R.string.settings_hearing_warning, R.string.settings_hearing_warning_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_hearing_warning)) },
                    supportingContent = { Text(stringResource(R.string.settings_hearing_warning_desc)) },
                    trailingContent = { Switch(settings.hearingWarningEnabled, viewModel::setHearingWarningEnabled) },
                    modifier = Modifier.clickable { viewModel.setHearingWarningEnabled(!settings.hearingWarningEnabled) }.testTag("settings_hearing_warning"),
                )
            }
            settingItem(R.string.settings_equalizer) {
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
            settingItem(R.string.settings_audio_quality, R.string.settings_audio_quality_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_audio_quality)) },
                    supportingContent = { Text(stringResource(R.string.settings_audio_quality_desc)) },
                    trailingContent = { Text(stringResource(settings.audio.streamQuality.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "audioquality" }.testTag("settings_audio_quality"),
                )
            }
            settingItem(R.string.settings_mono_audio, R.string.settings_mono_audio_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_mono_audio)) },
                    supportingContent = { Text(stringResource(R.string.settings_mono_audio_desc)) },
                    trailingContent = { Switch(settings.audio.monoAudio, viewModel::setMonoAudio) },
                    modifier = Modifier.clickable { viewModel.setMonoAudio(!settings.audio.monoAudio) }.testTag("settings_mono_audio"),
                )
            }
            settingItem(R.string.settings_leveling, R.string.settings_leveling_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_leveling)) },
                    supportingContent = { Text(stringResource(R.string.settings_leveling_desc)) },
                    trailingContent = { Switch(settings.audio.volumeLeveling, { viewModel.setAudio(settings.audio.copy(volumeLeveling = it)) }) },
                    modifier = Modifier.clickable { viewModel.setAudio(settings.audio.copy(volumeLeveling = !settings.audio.volumeLeveling)) },
                )
            }
            settingItem(R.string.settings_skip_silence, R.string.settings_skip_silence_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_skip_silence)) },
                    supportingContent = { Text(stringResource(R.string.settings_skip_silence_desc)) },
                    trailingContent = { Switch(settings.audio.skipSilence, { viewModel.setAudio(settings.audio.copy(skipSilence = it)) }) },
                    modifier = Modifier.clickable { viewModel.setAudio(settings.audio.copy(skipSilence = !settings.audio.skipSilence)) },
                )
            }
            settingItem(R.string.settings_podcast_speed, R.string.settings_podcast_speed_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_podcast_speed)) },
                    supportingContent = { Text(stringResource(R.string.settings_podcast_speed_desc)) },
                    trailingContent = { Text(speedLabel(settings.audio.podcastSpeed), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "speed" },
                )
            }

            if (!searching) item { Header(stringResource(R.string.settings_fade_header)) }
            settingItem(R.string.settings_fade_in, R.string.settings_fade_in_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_fade_in)) },
                    supportingContent = { Text(stringResource(R.string.settings_fade_in_desc)) },
                    trailingContent = { Switch(settings.audio.fadeInEnabled, viewModel::setFadeInEnabled) },
                    modifier = Modifier.clickable { viewModel.setFadeInEnabled(!settings.audio.fadeInEnabled) }.testTag("settings_fade_in"),
                )
            }
            settingItem(R.string.settings_fade_in_duration) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_fade_in_duration)) },
                    trailingContent = { Text(stringResource(R.string.settings_fade_seconds, settings.audio.fadeInSeconds), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "fadein" }.testTag("settings_fade_in_duration"),
                )
            }
            settingItem(R.string.settings_fade_out, R.string.settings_fade_out_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_fade_out)) },
                    supportingContent = { Text(stringResource(R.string.settings_fade_out_desc)) },
                    trailingContent = { Switch(settings.audio.fadeOutEnabled, viewModel::setFadeOutEnabled) },
                    modifier = Modifier.clickable { viewModel.setFadeOutEnabled(!settings.audio.fadeOutEnabled) }.testTag("settings_fade_out"),
                )
            }
            settingItem(R.string.settings_fade_out_duration) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_fade_out_duration)) },
                    trailingContent = { Text(stringResource(R.string.settings_fade_seconds, settings.audio.fadeOutSeconds), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "fadeout" }.testTag("settings_fade_out_duration"),
                )
            }
            settingItem(R.string.settings_fade_resume, R.string.settings_fade_resume_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_fade_resume)) },
                    supportingContent = { Text(stringResource(R.string.settings_fade_resume_desc)) },
                    trailingContent = { Switch(settings.audio.fadeOnResume, viewModel::setFadeOnResume) },
                    modifier = Modifier.clickable { viewModel.setFadeOnResume(!settings.audio.fadeOnResume) }.testTag("settings_fade_resume"),
                )
            }
            settingItem(R.string.settings_fade_skip, R.string.settings_fade_skip_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_fade_skip)) },
                    supportingContent = { Text(stringResource(R.string.settings_fade_skip_desc)) },
                    trailingContent = { Switch(settings.audio.fadeOnSkip, viewModel::setFadeOnSkip) },
                    modifier = Modifier.clickable { viewModel.setFadeOnSkip(!settings.audio.fadeOnSkip) }.testTag("settings_fade_skip"),
                )
            }

            if (!searching) item { Header(stringResource(R.string.settings_gestures_header)) }
            settingItem(R.string.settings_gesture_double_tap_artwork) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_gesture_double_tap_artwork)) },
                    trailingContent = { Text(stringResource(settings.gestures.doubleTapArtwork.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "gesture:DoubleTapArtwork" }.testTag("settings_gesture_double_tap_artwork"),
                )
            }
            settingItem(R.string.settings_gesture_double_tap_right) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_gesture_double_tap_right)) },
                    trailingContent = { Text(stringResource(settings.gestures.doubleTapRight.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "gesture:DoubleTapRight" }.testTag("settings_gesture_double_tap_right"),
                )
            }
            settingItem(R.string.settings_gesture_swipe_up) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_gesture_swipe_up)) },
                    trailingContent = { Text(stringResource(settings.gestures.swipeUp.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "gesture:SwipeUp" }.testTag("settings_gesture_swipe_up"),
                )
            }
            settingItem(R.string.settings_gesture_swipe_down) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_gesture_swipe_down)) },
                    trailingContent = { Text(stringResource(settings.gestures.swipeDown.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "gesture:SwipeDown" }.testTag("settings_gesture_swipe_down"),
                )
            }
            settingItem(R.string.settings_gesture_long_press) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_gesture_long_press)) },
                    trailingContent = { Text(stringResource(settings.gestures.longPressArtwork.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "gesture:LongPressArtwork" }.testTag("settings_gesture_long_press"),
                )
            }

            if (!searching) item { Header(stringResource(R.string.settings_skip_header)) }
            settingItem(R.string.settings_skip_intro, R.string.settings_skip_intro_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_skip_intro)) },
                    supportingContent = { Text(stringResource(R.string.settings_skip_intro_desc)) },
                    trailingContent = { Switch(settings.skipIntroEnabled, viewModel::setSkipIntro) },
                    modifier = Modifier.clickable { viewModel.setSkipIntro(!settings.skipIntroEnabled) }.testTag("settings_skip_intro"),
                )
            }
            settingItem(R.string.settings_default_intro) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_default_intro)) },
                    trailingContent = { Text(stringResource(R.string.settings_fade_seconds, settings.defaultIntroSeconds), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "skipintro" }.testTag("settings_default_intro"),
                )
            }
            settingItem(R.string.settings_skip_outro, R.string.settings_skip_outro_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_skip_outro)) },
                    supportingContent = { Text(stringResource(R.string.settings_skip_outro_desc)) },
                    trailingContent = { Switch(settings.skipOutroEnabled, viewModel::setSkipOutro) },
                    modifier = Modifier.clickable { viewModel.setSkipOutro(!settings.skipOutroEnabled) }.testTag("settings_skip_outro"),
                )
            }
            settingItem(R.string.settings_default_outro) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_default_outro)) },
                    trailingContent = { Text(stringResource(R.string.settings_fade_seconds, settings.defaultOutroSeconds), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "skipoutro" }.testTag("settings_default_outro"),
                )
            }
            settingItem(R.string.settings_skip_manage) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_skip_manage)) },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    modifier = Modifier.clickable { dialog = "skipmanage" }.testTag("settings_skip_manage"),
                )
            }

            if (!searching) item { Header(stringResource(R.string.settings_buttons_header)) }
            settingItem(R.string.settings_buttons_header) {
                PlayerButtonsPreview(settings.playerButtons)
            }
            settingItem(R.string.settings_pbtn_preset) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_pbtn_preset)) },
                    trailingContent = { Text(stringResource(settings.playerButtons.preset.label()), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "buttonpreset" }.testTag("settings_pbtn_preset"),
                )
            }
            listOf(
                com.spotineil.core.model.PlayerButtonKey.Shuffle to R.string.settings_pbtn_shuffle,
                com.spotineil.core.model.PlayerButtonKey.Repeat to R.string.settings_pbtn_repeat,
                com.spotineil.core.model.PlayerButtonKey.Like to R.string.settings_pbtn_like,
                com.spotineil.core.model.PlayerButtonKey.Download to R.string.settings_pbtn_download,
                com.spotineil.core.model.PlayerButtonKey.SleepTimer to R.string.settings_pbtn_sleep,
                com.spotineil.core.model.PlayerButtonKey.CarMode to R.string.settings_pbtn_car,
                com.spotineil.core.model.PlayerButtonKey.PartyMode to R.string.settings_pbtn_party,
            ).forEach { (key, titleRes) ->
                settingItem(titleRes) {
                    val hidden = key in settings.playerButtons.hidden
                    ListItem(
                        headlineContent = { Text(stringResource(titleRes)) },
                        trailingContent = {
                            Switch(checked = !hidden, onCheckedChange = { viewModel.setPlayerButtonHidden(key, !it) })
                        },
                        modifier = Modifier
                            .clickable { viewModel.setPlayerButtonHidden(key, !hidden) }
                            .testTag("settings_pbtn_" + key.name.lowercase()),
                    )
                }
            }
            if (!searching) {
                item {
                    Text(
                        stringResource(R.string.settings_pbtn_bottom_row),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                    )
                }
            }
            // Not a searchable row: in search results it showed under Playback for every query.
            if (!searching) item(key = "pbtn_bottom_reorder") {
                val reorderListState = androidx.compose.foundation.lazy.rememberLazyListState()
                // Local copy while dragging (like the playlist screen): several moves can fire
                // before the saved settings come back, and each must build on the one before.
                val savedOrder = settings.playerButtons.bottomRowOrder
                var order by remember(savedOrder) { mutableStateOf(savedOrder) }
                val reorderState = rememberReorderableLazyListState(reorderListState) { from, to ->
                    if (from.index in order.indices && to.index in order.indices) {
                        order = order.toMutableList().apply { add(to.index, removeAt(from.index)) }
                        viewModel.setBottomButtonOrder(order)
                    }
                }
                LazyColumn(
                    state = reorderListState,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp),
                ) {
                    itemsIndexed(order, key = { _, button -> button.name }) { _, button ->
                        ReorderableItem(reorderState, key = button.name) { dragging ->
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.DragHandle,
                                    stringResource(R.string.settings_pbtn_bottom_row),
                                    Modifier.draggableHandle().padding(end = 12.dp),
                                    tint = if (dragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Icon(playerButtonIcon(button), null)
                                Spacer(Modifier.width(12.dp))
                                Text(stringResource(button.label()), Modifier.weight(1f))
                                Switch(
                                    checked = button !in settings.playerButtons.hidden,
                                    onCheckedChange = { viewModel.setPlayerButtonHidden(button, !it) },
                                )
                            }
                        }
                    }
                }
            }
            settingItem(R.string.settings_pbtn_reset) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_pbtn_reset), color = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable { dialog = "buttonreset" }.testTag("settings_pbtn_reset"),
                )
            }

            }
            settingsSection(SettingsPage.Downloads, R.string.settings_downloads) {
            settingItem(R.string.settings_downloads_storage, R.string.settings_storage_total) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_downloads_storage)) },
                    supportingContent = { Text(stringResource(R.string.settings_storage_total) + ": " + Formatter.formatShortFileSize(context, summary.totalBytes)) },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    modifier = Modifier.clickable(onClick = onStorage),
                )
            }
            settingItem(R.string.settings_download_format) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_download_format)) },
                    supportingContent = { Text(stringResource(com.spotineil.core.ui.songFormatHint(settings.downloads.format))) },
                    trailingContent = {
                        Text(stringResource(com.spotineil.core.ui.songFormatName(settings.downloads.format)), color = MaterialTheme.colorScheme.primary)
                    },
                    modifier = Modifier.clickable { dialog = "dlformat" },
                )
            }
            settingItem(R.string.settings_download_ask, R.string.settings_download_ask_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_download_ask)) },
                    supportingContent = { Text(stringResource(R.string.settings_download_ask_desc)) },
                    trailingContent = {
                        Switch(settings.downloads.ask, { viewModel.setDownloads(settings.downloads.copy(ask = it)) }, Modifier.testTag("settings_download_ask"))
                    },
                )
            }
            settingItem(
                R.string.settings_download_folder,
                R.string.settings_download_folder_default,
                R.string.settings_download_folder_change,
            ) {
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
            settingItem(R.string.settings_download_wifi_only, R.string.settings_download_wifi_only_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_download_wifi_only)) },
                    supportingContent = { Text(stringResource(R.string.settings_download_wifi_only_desc)) },
                    trailingContent = {
                        Switch(settings.downloads.wifiOnly, { viewModel.setDownloadsWifiOnly(it) }, Modifier.testTag("settings_download_wifi_only"))
                    },
                    modifier = Modifier.clickable { viewModel.setDownloadsWifiOnly(!settings.downloads.wifiOnly) },
                )
            }
            settingItem(R.string.settings_download_limit, R.string.settings_download_limit_desc) {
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
            settingItem(R.string.settings_podcast_auto_download, R.string.settings_podcast_auto_download_desc) {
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
            settingItem(R.string.settings_download_parallel, R.string.settings_download_parallel_desc) {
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

            }
            settingsSection(SettingsPage.Downloads, R.string.settings_video_downloads) {
            settingItem(R.string.settings_video_quality, R.string.settings_video_quality_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_video_quality)) },
                    supportingContent = { Text(stringResource(R.string.settings_video_quality_desc)) },
                    trailingContent = { Text(com.spotineil.core.ui.videoQualityName(settings.downloads.video.quality), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "videoquality" }.testTag("settings_video_quality"),
                )
            }
            settingItem(R.string.settings_video_format) {
                val format = settings.downloads.video.format
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_video_format)) },
                    supportingContent = { Text(stringResource(com.spotineil.core.ui.videoFormatHint(format))) },
                    trailingContent = { Text(format.name.uppercase(), color = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier.clickable { dialog = "videoformat" }.testTag("settings_video_format"),
                )
            }
            settingItem(R.string.settings_download_ask, R.string.settings_video_ask_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_download_ask)) },
                    supportingContent = { Text(stringResource(R.string.settings_video_ask_desc)) },
                    trailingContent = {
                        Switch(settings.downloads.video.ask, { viewModel.setDownloads(settings.downloads.copy(video = settings.downloads.video.copy(ask = it))) }, Modifier.testTag("settings_video_ask"))
                    },
                )
            }
            settingItem(R.string.settings_video_folder, R.string.settings_video_folder_default) {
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

            }
            settingsSection(SettingsPage.Listening, R.string.settings_listening) {
                settingItem(R.string.settings_goals_enable, R.string.settings_goals_enable_desc) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_goals_enable)) },
                        supportingContent = { Text(stringResource(R.string.settings_goals_enable_desc)) },
                        trailingContent = { Switch(settings.goalsEnabled, viewModel::setGoalsEnabled) },
                        modifier = Modifier.clickable { viewModel.setGoalsEnabled(!settings.goalsEnabled) }.testTag("settings_goals"),
                    )
                }
                settingItem(R.string.settings_goal_daily) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_goal_daily)) },
                        trailingContent = { Text(stringResource(R.string.settings_goal_minutes, settings.dailyGoalMinutes), color = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable { dialog = "goaldaily" }.testTag("settings_goal_daily"),
                    )
                }
                settingItem(R.string.settings_goal_weekly) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_goal_weekly)) },
                        trailingContent = { Text(stringResource(R.string.settings_goal_minutes, settings.weeklyGoalMinutes), color = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable { dialog = "goalweekly" }.testTag("settings_goal_weekly"),
                    )
                }
                settingItem(R.string.settings_goal_reminders, R.string.settings_goal_reminders_desc) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_goal_reminders)) },
                        supportingContent = { Text(stringResource(R.string.settings_goal_reminders_desc)) },
                        trailingContent = { Switch(settings.goalRemindersEnabled, viewModel::setGoalRemindersEnabled) },
                        modifier = Modifier.clickable { viewModel.setGoalRemindersEnabled(!settings.goalRemindersEnabled) }.testTag("settings_goal_reminders"),
                    )
                }
                settingItem(R.string.settings_goal_reminder_time) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_goal_reminder_time)) },
                        trailingContent = {
                            Text(
                                String.format(java.util.Locale.US, "%02d:%02d", settings.goalReminderHour, settings.goalReminderMinute),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        },
                        modifier = Modifier.clickable { dialog = "goalreminder" }.testTag("settings_goal_reminder_time"),
                    )
                }
                settingItem(R.string.settings_goal_reset) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_goal_reset), color = MaterialTheme.colorScheme.error) },
                        modifier = Modifier.clickable { dialog = "goalreset" }.testTag("settings_goal_reset"),
                    )
                }
                settingItem(R.string.settings_timeline_open) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_timeline_open)) },
                        trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                        modifier = Modifier.clickable(onClick = onOpenTimeline).testTag("settings_timeline_open"),
                    )
                }
            }
            settingsSection(SettingsPage.Library, R.string.settings_library) {
                settingItem(R.string.settings_cleanup_enable, R.string.settings_cleanup_enable_desc) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_cleanup_enable)) },
                        supportingContent = { Text(stringResource(R.string.settings_cleanup_enable_desc)) },
                        trailingContent = { Switch(settings.playlistCleanup.enabled, viewModel::setCleanupEnabled) },
                        modifier = Modifier.clickable { viewModel.setCleanupEnabled(!settings.playlistCleanup.enabled) }.testTag("settings_cleanup"),
                    )
                }
                settingItem(R.string.settings_cleanup_duplicates) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_cleanup_duplicates)) },
                        trailingContent = { Switch(settings.playlistCleanup.checkDuplicates, viewModel::setCleanupCheckDuplicates) },
                        modifier = Modifier.clickable { viewModel.setCleanupCheckDuplicates(!settings.playlistCleanup.checkDuplicates) }.testTag("settings_cleanup_duplicates"),
                    )
                }
                settingItem(R.string.settings_cleanup_unavailable) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_cleanup_unavailable)) },
                        trailingContent = { Switch(settings.playlistCleanup.checkUnavailable, viewModel::setCleanupCheckUnavailable) },
                        modifier = Modifier.clickable { viewModel.setCleanupCheckUnavailable(!settings.playlistCleanup.checkUnavailable) }.testTag("settings_cleanup_unavailable"),
                    )
                }
                settingItem(R.string.settings_cleanup_inactive) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_cleanup_inactive)) },
                        trailingContent = { Switch(settings.playlistCleanup.checkInactive, viewModel::setCleanupCheckInactive) },
                        modifier = Modifier.clickable { viewModel.setCleanupCheckInactive(!settings.playlistCleanup.checkInactive) }.testTag("settings_cleanup_inactive"),
                    )
                }
                settingItem(R.string.settings_cleanup_frequency) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_cleanup_frequency)) },
                        trailingContent = { Text(stringResource(settings.playlistCleanup.reminderFrequency.label()), color = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.clickable { dialog = "cleanupfreq" }.testTag("settings_cleanup_frequency"),
                    )
                }
                settingItem(R.string.settings_cleanup_auto_apply, R.string.settings_cleanup_auto_apply_desc) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_cleanup_auto_apply)) },
                        supportingContent = { Text(stringResource(R.string.settings_cleanup_auto_apply_desc)) },
                        trailingContent = { Switch(settings.playlistCleanup.autoApplyDuplicates, viewModel::setCleanupAutoApply) },
                        modifier = Modifier.clickable { viewModel.setCleanupAutoApply(!settings.playlistCleanup.autoApplyDuplicates) }.testTag("settings_cleanup_auto_apply"),
                    )
                }
                settingItem(R.string.autoplay_blocked_title) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.autoplay_blocked_title)) },
                        trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                        modifier = Modifier.clickable { dialog = "autoplayBlocks" }.testTag("settings_autoplay_blocks"),
                    )
                }
            }
            settingsSection(SettingsPage.Data, R.string.settings_data) {
            settingItem(R.string.settings_data_saver, R.string.settings_data_saver_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_data_saver)) },
                    supportingContent = { Text(stringResource(R.string.settings_data_saver_desc)) },
                    trailingContent = { Switch(settings.dataSaver, viewModel::setDataSaver) },
                    modifier = Modifier.clickable { viewModel.setDataSaver(!settings.dataSaver) },
                )
            }
            settingItem(R.string.settings_clear_cache, R.string.settings_clear_cache_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_clear_cache)) },
                    supportingContent = { Text(stringResource(R.string.settings_clear_cache_desc)) },
                    modifier = Modifier.clickable { viewModel.clearCache() },
                )
            }

            }
            settingsSection(SettingsPage.Data, R.string.settings_backup_header) {
            settingItem(R.string.settings_backup, R.string.settings_backup_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_backup)) },
                    supportingContent = { Text(stringResource(R.string.settings_backup_desc)) },
                    modifier = Modifier.clickable { exportLauncher.launch("Spotineil-backup-${java.time.LocalDate.now()}.json") },
                )
            }
            settingItem(R.string.settings_restore, R.string.settings_restore_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_restore)) },
                    supportingContent = { Text(stringResource(R.string.settings_restore_desc)) },
                    modifier = Modifier.clickable { restoreLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                )
            }
            settingItem(R.string.settings_auto_backup, R.string.settings_auto_backup_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_auto_backup)) },
                    supportingContent = { Text(stringResource(R.string.settings_auto_backup_desc)) },
                    trailingContent = { Switch(settings.autoBackupEnabled, viewModel::setAutoBackupEnabled) },
                    modifier = Modifier.clickable { viewModel.setAutoBackupEnabled(!settings.autoBackupEnabled) }.testTag("settings_auto_backup"),
                )
            }
            if (settings.autoBackupEnabled) {
                settingItem(R.string.settings_auto_backup_file, R.string.settings_auto_backup_file_desc) {
                    val fileName = settings.autoBackupUri?.let { uri ->
                        runCatching { Uri.decode(Uri.parse(uri).lastPathSegment) }.getOrNull()?.takeIf { it.isNotBlank() }
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_auto_backup_file)) },
                        supportingContent = { Text(fileName ?: stringResource(R.string.settings_auto_backup_choose)) },
                        trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                        modifier = Modifier.clickable { autoBackupLauncher.launch("Spotineil-backup-auto.json") }.testTag("settings_auto_backup_file"),
                    )
                }
                settingItem(R.string.settings_auto_backup_frequency) {
                    val intervalLabel = stringResource(
                        when (settings.autoBackupIntervalDays) {
                            1 -> R.string.settings_auto_backup_daily
                            30 -> R.string.settings_auto_backup_monthly
                            else -> R.string.settings_auto_backup_weekly
                        },
                    )
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_auto_backup_frequency)) },
                        supportingContent = { Text(intervalLabel) },
                        modifier = Modifier.clickable { dialog = "autoBackupInterval" }.testTag("settings_auto_backup_frequency"),
                    )
                }
                settingItem(R.string.settings_auto_backup_last) {
                    val lastText = if (settings.autoBackupLastAt <= 0L) {
                        stringResource(R.string.settings_auto_backup_never)
                    } else {
                        java.text.DateFormat.getDateTimeInstance().format(java.util.Date(settings.autoBackupLastAt))
                    }
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_auto_backup_last)) },
                        supportingContent = { Text(lastText) },
                        trailingContent = {
                            TextButton(onClick = { viewModel.backupNow() }) {
                                Text(stringResource(R.string.settings_auto_backup_now))
                            }
                        },
                        modifier = Modifier.testTag("settings_auto_backup_last"),
                    )
                }
            }
            if (loggedIn) {
                settingItem(R.string.settings_auto_backup_google) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_auto_backup_google), style = MaterialTheme.typography.bodyMedium) },
                        modifier = Modifier.testTag("settings_auto_backup_google"),
                    )
                }
            }

            }
            settingsSection(SettingsPage.General, R.string.settings_general) {
            settingItem(R.string.settings_language) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_language)) },
                    supportingContent = { Text(stringResource(settings.language.label())) },
                    modifier = Modifier.clickable { dialog = "language" },
                )
            }
            if (loggedIn) {
                settingItem(R.string.settings_logout) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.settings_logout), color = MaterialTheme.colorScheme.error) },
                        modifier = Modifier.clickable { dialog = "logout" },
                    )
                }
            }
            settingItem(R.string.settings_about, R.string.settings_about_desc) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.settings_about)) },
                    supportingContent = { Text(stringResource(R.string.settings_about_desc)) },
                    leadingContent = { Icon(Icons.Rounded.Info, null) },
                    trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
                    modifier = Modifier.clickable(onClick = onAbout),
                )
            }
            }
            if (page == SettingsPage.Root || searching) {
            if (!searching) {
                item {
                    Text(
                        stringResource(R.string.settings_attribution),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            settingItem(R.string.settings_support, R.string.settings_support_desc, R.string.settings_visit_site, R.string.settings_share) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    OutlinedButton(onClick = { openUrl(context, SITE_URL) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Public, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_visit_site))
                    }
                    Spacer(Modifier.height(8.dp))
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
                    OutlinedButton(onClick = { shareApp(context) }, modifier = Modifier.fillMaxWidth().testTag("settings_share")) {
                        Icon(Icons.Rounded.Share, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.settings_share))
                    }
                }
            }
            }
            if (searching && shown == 0) {
                item {
                    Text(
                        stringResource(R.string.settings_search_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 32.dp),
                    )
                }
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
        "background" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.settings_background)) },
            text = {
                Column {
                    BackgroundChoice(Icons.Rounded.Image, stringResource(R.string.settings_background_choose_picture)) {
                        dialog = null
                        backgroundPictureLauncher.launch(arrayOf("image/*"))
                    }
                    BackgroundChoice(Icons.Rounded.Movie, stringResource(R.string.settings_background_choose_video)) {
                        dialog = null
                        backgroundVideoLauncher.launch(arrayOf("video/*"))
                    }
                    if (settings.backgroundUri != null) {
                        BackgroundChoice(Icons.Rounded.Delete, stringResource(R.string.settings_background_remove)) {
                            dialog = null
                            viewModel.setBackground(null, false)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.settings_cancel)) } },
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
        "autoBackupInterval" -> ChoiceDialog(
            title = stringResource(R.string.settings_auto_backup_frequency),
            options = com.spotineil.core.model.AutoBackupPlan.INTERVAL_CHOICES_DAYS,
            selected = settings.autoBackupIntervalDays,
            label = {
                stringResource(
                    when (it) {
                        1 -> R.string.settings_auto_backup_daily
                        30 -> R.string.settings_auto_backup_monthly
                        else -> R.string.settings_auto_backup_weekly
                    },
                )
            },
            onSelect = { viewModel.setAutoBackupInterval(it); dialog = null },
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
        "playerdisplay" -> ChoiceDialog(
            title = stringResource(R.string.settings_player_display),
            options = com.spotineil.core.model.MiniPlayerDisplay.entries.toList(),
            selected = settings.miniPlayerDisplay,
            label = { stringResource(it.label()) },
            onSelect = { viewModel.setMiniPlayerDisplay(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "hearingcap" -> ChoiceDialog(
            title = stringResource(R.string.settings_hearing_cap),
            options = listOf(100, 90, 80, 70, 60, 50),
            selected = settings.hearingCapPercent,
            label = {
                if (it >= 100) stringResource(R.string.settings_hearing_cap_off)
                else stringResource(R.string.settings_hearing_cap_percent, it)
            },
            onSelect = { viewModel.setHearingCapPercent(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "audioquality" -> ChoiceDialog(
            title = stringResource(R.string.settings_audio_quality),
            options = com.spotineil.core.model.AudioStreamQuality.entries.toList(),
            selected = settings.audio.streamQuality,
            label = { stringResource(it.label()) },
            onSelect = { viewModel.setAudioQuality(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "fadein" -> ChoiceDialog(
            title = stringResource(R.string.settings_fade_in_duration),
            options = (1..10).toList(),
            selected = settings.audio.fadeInSeconds,
            label = { stringResource(R.string.settings_fade_seconds, it) },
            onSelect = { viewModel.setFadeInSeconds(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "fadeout" -> ChoiceDialog(
            title = stringResource(R.string.settings_fade_out_duration),
            options = (1..10).toList(),
            selected = settings.audio.fadeOutSeconds,
            label = { stringResource(R.string.settings_fade_seconds, it) },
            onSelect = { viewModel.setFadeOutSeconds(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "skipintro" -> ChoiceDialog(
            title = stringResource(R.string.settings_default_intro),
            options = listOf(0, 5, 10, 15, 30, 60),
            selected = settings.defaultIntroSeconds,
            label = { stringResource(R.string.settings_fade_seconds, it) },
            onSelect = { viewModel.setDefaultIntroSeconds(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "skipoutro" -> ChoiceDialog(
            title = stringResource(R.string.settings_default_outro),
            options = listOf(0, 5, 10, 15, 30, 60),
            selected = settings.defaultOutroSeconds,
            label = { stringResource(R.string.settings_fade_seconds, it) },
            onSelect = { viewModel.setDefaultOutroSeconds(it); dialog = null },
            onDismiss = { dialog = null },
        )
        "skipmanage" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.settings_skip_manage)) },
            text = {
                if (savedSkips.isEmpty()) {
                    Text(stringResource(R.string.settings_skip_manage_empty))
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(savedSkips.entries.toList(), key = { it.key }) { (mediaId, segment) ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        segment.title.ifBlank { mediaId },
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        skipClock(segment.introMs) + " → " + skipClock(segment.outroStartMs),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { viewModel.deleteSkipSegment(mediaId) }) {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        stringResource(R.string.settings_skip_clear),
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.settings_cancel)) }
            },
        )
        "logout" -> AlertDialog(containerColor = dialogContainer(), 
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.settings_logout)) },
            text = { Text(stringResource(R.string.settings_logout_confirm)) },
            confirmButton = { TextButton(onClick = { dialog = null; viewModel.logout() }) { Text(stringResource(R.string.settings_logout)) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.settings_cancel)) } },
        )
        "lyrichighlight" -> ChoiceDialog(
            title = stringResource(R.string.settings_lyrics_highlight),
            options = com.spotineil.core.model.LyricsHighlight.entries.toList(),
            selected = settings.lyricsAppearance.highlight,
            label = { stringResource(it.label()) },
            onSelect = { picked ->
                viewModel.updateLyricsAppearance { it.copy(highlight = picked) }
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "lyricanimation" -> ChoiceDialog(
            title = stringResource(R.string.settings_lyrics_animation),
            options = com.spotineil.core.model.LyricsAnimation.entries.toList(),
            selected = settings.lyricsAppearance.animation,
            label = { stringResource(it.label()) },
            onSelect = { picked ->
                viewModel.updateLyricsAppearance { it.copy(animation = picked) }
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "lyricbackground" -> ChoiceDialog(
            title = stringResource(R.string.settings_lyrics_background),
            options = com.spotineil.core.model.LyricsBackground.entries.toList(),
            selected = settings.lyricsAppearance.background,
            label = { stringResource(it.label()) },
            onSelect = { picked ->
                viewModel.updateLyricsAppearance { it.copy(background = picked) }
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "lyricshade" -> ChoiceDialog(
            title = stringResource(R.string.settings_lyrics_shade),
            options = com.spotineil.core.model.LyricsShade.entries.toList(),
            selected = settings.lyricsAppearance.shade,
            label = { stringResource(it.label()) },
            onSelect = { picked ->
                viewModel.updateLyricsAppearance { it.copy(shade = picked) }
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "lyriclayout" -> ChoiceDialog(
            title = stringResource(R.string.settings_lyrics_layout),
            options = com.spotineil.core.model.LyricsLayout.entries.toList(),
            selected = settings.lyricsAppearance.layout,
            label = { stringResource(it.label()) },
            onSelect = { picked ->
                viewModel.updateLyricsAppearance { it.copy(layout = picked) }
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "lyricfont" -> ChoiceDialog(
            title = stringResource(R.string.settings_lyrics_font),
            options = listOf<com.spotineil.core.model.AppFont?>(null) + com.spotineil.core.model.AppFont.entries,
            selected = settings.lyricsAppearance.font,
            label = { picked ->
                if (picked == null) stringResource(R.string.settings_lyrics_font_follow)
                else stringResource(picked.label())
            },
            onSelect = { picked ->
                viewModel.updateLyricsAppearance { it.copy(font = picked) }
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "lyricfontsize" -> GoalMinutesDialog(
            title = stringResource(R.string.settings_lyrics_font_size),
            initial = (settings.lyricsAppearance.fontScale * 100).toInt(),
            min = 80,
            max = 160,
            step = 5,
            onSave = { picked ->
                viewModel.updateLyricsAppearance { it.copy(fontScale = picked / 100f) }
            },
            onDismiss = { dialog = null },
            labelRes = R.string.settings_lyrics_font_size_value,
        )
        "lyricweight" -> ChoiceDialog(
            title = stringResource(R.string.settings_lyrics_weight),
            options = com.spotineil.core.model.LyricsWeight.entries.toList(),
            selected = settings.lyricsAppearance.weight,
            label = { stringResource(it.label()) },
            onSelect = { picked ->
                viewModel.updateLyricsAppearance { it.copy(weight = picked) }
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "lyricsactive" -> ChoiceDialog(
            title = stringResource(R.string.settings_lyrics_active_color),
            options = com.spotineil.core.model.TextColor.entries.toList(),
            selected = settings.lyricsAppearance.activeColor,
            label = { stringResource(it.label()) },
            swatch = { TextColorSwatch(it) },
            onSelect = { picked ->
                viewModel.updateLyricsAppearance { it.copy(activeColor = picked) }
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "lyricsinactive" -> ChoiceDialog(
            title = stringResource(R.string.settings_lyrics_inactive_color),
            options = com.spotineil.core.model.TextColor.entries.toList(),
            selected = settings.lyricsAppearance.inactiveColor,
            label = { stringResource(it.label()) },
            swatch = { TextColorSwatch(it) },
            onSelect = { picked ->
                viewModel.updateLyricsAppearance { it.copy(inactiveColor = picked) }
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "lyricsreset" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.settings_lyrics_reset)) },
            text = { Text(stringResource(R.string.settings_lyrics_reset_confirm)) },
            confirmButton = {
                TextButton(onClick = { viewModel.resetLyricsAppearance(); dialog = null }) {
                    Text(stringResource(R.string.settings_lyrics_reset), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.settings_cancel)) }
            },
        )
        "buttonpreset" -> ChoiceDialog(
            title = stringResource(R.string.settings_pbtn_preset),
            options = com.spotineil.core.model.PlayerButtonPreset.entries.toList(),
            selected = settings.playerButtons.preset,
            label = { stringResource(it.label()) },
            onSelect = { picked ->
                viewModel.applyPlayerButtonPreset(picked)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "buttonreset" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.settings_pbtn_reset)) },
            text = { Text(stringResource(R.string.settings_pbtn_reset_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setPlayerButtonsLayout(com.spotineil.core.model.PlayerButtonLayout())
                    dialog = null
                }) {
                    Text(stringResource(R.string.settings_pbtn_reset), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.settings_cancel)) }
            },
        )
        "cleanupfreq" -> ChoiceDialog(
            title = stringResource(R.string.settings_cleanup_frequency),
            options = com.spotineil.core.model.CleanupReminderFrequency.entries.toList(),
            selected = settings.playlistCleanup.reminderFrequency,
            label = { stringResource(it.label()) },
            onSelect = { picked ->
                viewModel.setCleanupFrequency(picked)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        "autoplayBlocks" -> {
            val blocked by viewModel.autoplayBlocks.collectAsStateWithLifecycle()
            AlertDialog(
                containerColor = dialogContainer(),
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(R.string.autoplay_blocked_title)) },
                text = {
                    if (blocked.isEmpty()) {
                        Text(stringResource(R.string.autoplay_blocked_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            blocked.forEach { block ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        if (block.mediaId.isNotBlank()) "${block.title} \u2014 ${block.artist}" else block.artist,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = { viewModel.unblockAutoplay(block) }) {
                                        Text(stringResource(R.string.autoplay_blocked_unblock))
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    if (blocked.isNotEmpty()) {
                        TextButton(onClick = { viewModel.clearAutoplayBlocks() }) {
                            Text(stringResource(R.string.autoplay_blocked_clear), color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.settings_cancel)) } },
            )
        }
        "goaldaily" -> GoalMinutesDialog(
            title = stringResource(R.string.settings_goal_daily),
            initial = settings.dailyGoalMinutes,
            min = 5,
            max = 480,
            step = 5,
            onSave = { viewModel.setDailyGoalMinutes(it) },
            onDismiss = { dialog = null },
        )
        "goalweekly" -> GoalMinutesDialog(
            title = stringResource(R.string.settings_goal_weekly),
            initial = settings.weeklyGoalMinutes,
            min = 30,
            max = 1500,
            step = 15,
            onSave = { viewModel.setWeeklyGoalMinutes(it) },
            onDismiss = { dialog = null },
        )
        "goalreminder" -> {
            val timePickerState = androidx.compose.material3.rememberTimePickerState(
                initialHour = settings.goalReminderHour,
                initialMinute = settings.goalReminderMinute,
                is24Hour = true,
            )
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(stringResource(R.string.settings_goal_reminder_time)) },
                text = { androidx.compose.material3.TimePicker(state = timePickerState) },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.setGoalReminderTime(timePickerState.hour, timePickerState.minute)
                        dialog = null
                    }) { Text(stringResource(android.R.string.ok)) }
                },
                dismissButton = {
                    TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.settings_cancel)) }
                },
            )
        }
        "goalreset" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.settings_goal_reset)) },
            text = { Text(stringResource(R.string.settings_goal_reset_confirm)) },
            confirmButton = {
                TextButton(onClick = { viewModel.resetGoalStats(); dialog = null }) {
                    Text(stringResource(R.string.settings_goal_reset), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text(stringResource(R.string.settings_cancel)) }
            },
        )
        else -> {
            // Player gesture rows open "gesture:<slot>"; one dialog serves all five.
            val slot = dialog?.removePrefix("gesture:")
                ?.let { runCatching { com.spotineil.core.model.GestureSlot.valueOf(it) }.getOrNull() }
            if (slot != null) {
                ChoiceDialog(
                    title = stringResource(slot.label()),
                    options = com.spotineil.core.model.GestureAction.entries.toList(),
                    selected = settings.gestures.actionFor(slot),
                    label = { stringResource(it.label()) },
                    onSelect = { viewModel.setGesture(slot, it); dialog = null },
                    onDismiss = { dialog = null },
                )
            }
        }
    }
}

private fun com.spotineil.core.model.GestureSlot.label() = when (this) {
    com.spotineil.core.model.GestureSlot.DoubleTapArtwork -> R.string.settings_gesture_double_tap_artwork
    com.spotineil.core.model.GestureSlot.DoubleTapRight -> R.string.settings_gesture_double_tap_right
    com.spotineil.core.model.GestureSlot.SwipeUp -> R.string.settings_gesture_swipe_up
    com.spotineil.core.model.GestureSlot.SwipeDown -> R.string.settings_gesture_swipe_down
    com.spotineil.core.model.GestureSlot.LongPressArtwork -> R.string.settings_gesture_long_press
}

private fun com.spotineil.core.model.GestureAction.label() = when (this) {
    com.spotineil.core.model.GestureAction.None -> R.string.settings_gesture_none
    com.spotineil.core.model.GestureAction.Like -> R.string.settings_gesture_like
    com.spotineil.core.model.GestureAction.OpenLyrics -> R.string.settings_gesture_open_lyrics
    com.spotineil.core.model.GestureAction.Minimize -> R.string.settings_gesture_minimize
    com.spotineil.core.model.GestureAction.Forward10 -> R.string.settings_gesture_forward10
    com.spotineil.core.model.GestureAction.Back10 -> R.string.settings_gesture_back10
    com.spotineil.core.model.GestureAction.Next -> R.string.settings_gesture_next
    com.spotineil.core.model.GestureAction.Previous -> R.string.settings_gesture_previous
    com.spotineil.core.model.GestureAction.TogglePlayPause -> R.string.settings_gesture_toggle_play
    com.spotineil.core.model.GestureAction.CoverSheet -> R.string.settings_gesture_cover_sheet
    com.spotineil.core.model.GestureAction.Visualizer -> R.string.settings_gesture_visualizer
}

private fun com.spotineil.core.model.MiniPlayerDisplay.label() = when (this) {
    com.spotineil.core.model.MiniPlayerDisplay.Bottom -> R.string.settings_player_display_bottom
    com.spotineil.core.model.MiniPlayerDisplay.FloatingIcon -> R.string.settings_player_display_floating_icon
    com.spotineil.core.model.MiniPlayerDisplay.FloatingBar -> R.string.settings_player_display_floating_bar
}

private fun ThemeMode.label() = when (this) {
    ThemeMode.System -> R.string.settings_theme_system
    ThemeMode.Light -> R.string.settings_theme_light
    ThemeMode.Dark -> R.string.settings_theme_dark
    ThemeMode.Amoled -> R.string.settings_theme_amoled
    ThemeMode.Glass -> R.string.settings_theme_glass
    ThemeMode.SoftGlass -> R.string.settings_theme_soft_glass
    ThemeMode.Midnight -> R.string.settings_theme_midnight
    ThemeMode.Sepia -> R.string.settings_theme_sepia
    ThemeMode.HighContrast -> R.string.settings_theme_high_contrast
}

/** The background a theme paints: shown beside its name, so the choice is visible. */
private fun ThemeMode.previewBackground(): Brush = when (this) {
    ThemeMode.System -> Brush.linearGradient(listOf(Color(0xFFF2F2F2), Color(0xFF1E1E1E)))
    ThemeMode.Light -> SolidColor(Color(0xFFFAFAFA))
    ThemeMode.Dark -> SolidColor(Color(0xFF121212))
    ThemeMode.Amoled -> SolidColor(Color.Black)
    ThemeMode.Glass -> Brush.linearGradient(listOf(Color(0xFF0D1230), Color(0xFF1A1745), Color(0xFF0B2E3E)))
    ThemeMode.SoftGlass -> Brush.linearGradient(listOf(Color(0xFF23232B), Color(0xFF0B0B0F), Color(0xFF17171D)))
    ThemeMode.Midnight -> SolidColor(Color(0xFF0E1630))
    ThemeMode.Sepia -> SolidColor(Color(0xFFF4ECD8))
    ThemeMode.HighContrast -> SolidColor(Color.Black)
}

/** The colour of the text a theme draws. */
private fun ThemeMode.previewText(): Color = when (this) {
    ThemeMode.System -> Color(0xFF8A8A8A)
    ThemeMode.Light, ThemeMode.Sepia -> Color(0xFF121212)
    ThemeMode.Dark, ThemeMode.Amoled, ThemeMode.Glass, ThemeMode.SoftGlass, ThemeMode.Midnight, ThemeMode.HighContrast -> Color.White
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

private fun com.spotineil.core.model.AudioStreamQuality.label() = when (this) {
    com.spotineil.core.model.AudioStreamQuality.Low -> R.string.settings_audio_quality_low
    com.spotineil.core.model.AudioStreamQuality.Normal -> R.string.settings_audio_quality_normal
    com.spotineil.core.model.AudioStreamQuality.High -> R.string.settings_audio_quality_high
}

private fun com.spotineil.core.model.TextSize.label() = when (this) {
    com.spotineil.core.model.TextSize.Small -> R.string.settings_text_small
    com.spotineil.core.model.TextSize.Normal -> R.string.settings_text_normal
    com.spotineil.core.model.TextSize.Large -> R.string.settings_text_large
    com.spotineil.core.model.TextSize.Larger -> R.string.settings_text_larger
    com.spotineil.core.model.TextSize.XLarge -> R.string.settings_text_xlarge
    com.spotineil.core.model.TextSize.Huge -> R.string.settings_text_huge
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
    AppLanguage.Portuguese -> R.string.settings_language_pt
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

private fun skipClock(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0) / 1000)
    return String.format(java.util.Locale.US, "%d:%02d", totalSeconds / 60, totalSeconds % 60)
}

/** A goal target picker: a slider in whole minutes, applied on OK. */
@Composable
private fun GoalMinutesDialog(
    title: String,
    initial: Int,
    min: Int,
    max: Int,
    step: Int,
    onSave: (Int) -> Unit,
    onDismiss: () -> Unit,
    labelRes: Int = R.string.settings_goal_minutes,
) {
    var draft by remember(initial) { mutableFloatStateOf(initial.toFloat()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(
                    stringResource(labelRes, draft.toInt()),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Slider(
                    value = draft,
                    onValueChange = { draft = it },
                    valueRange = min.toFloat()..max.toFloat(),
                    steps = ((max - min) / step - 1).coerceAtLeast(0),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft.toInt()); onDismiss() }) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

private fun com.spotineil.core.model.LyricsHighlight.label() = when (this) {
    com.spotineil.core.model.LyricsHighlight.Solid -> R.string.settings_lyrics_hl_solid
    com.spotineil.core.model.LyricsHighlight.Gradient -> R.string.settings_lyrics_hl_gradient
    com.spotineil.core.model.LyricsHighlight.Underline -> R.string.settings_lyrics_hl_underline
    com.spotineil.core.model.LyricsHighlight.Glow -> R.string.settings_lyrics_hl_glow
    com.spotineil.core.model.LyricsHighlight.WordReveal -> R.string.settings_lyrics_hl_word
}

private fun com.spotineil.core.model.LyricsAnimation.label() = when (this) {
    com.spotineil.core.model.LyricsAnimation.Fade -> R.string.settings_lyrics_anim_fade
    com.spotineil.core.model.LyricsAnimation.SlideUp -> R.string.settings_lyrics_anim_slide
    com.spotineil.core.model.LyricsAnimation.Scale -> R.string.settings_lyrics_anim_scale
    com.spotineil.core.model.LyricsAnimation.WordReveal -> R.string.settings_lyrics_anim_word
    com.spotineil.core.model.LyricsAnimation.None -> R.string.settings_gesture_none
}

private fun com.spotineil.core.model.LyricsBackground.label() = when (this) {
    com.spotineil.core.model.LyricsBackground.Default -> R.string.settings_text_color_default
    com.spotineil.core.model.LyricsBackground.Solid -> R.string.settings_lyrics_bg_solid
    com.spotineil.core.model.LyricsBackground.Dark -> R.string.settings_lyrics_bg_dark
    com.spotineil.core.model.LyricsBackground.Gradient -> R.string.settings_lyrics_bg_gradient
    com.spotineil.core.model.LyricsBackground.Accent -> R.string.settings_lyrics_bg_accent
}

private fun com.spotineil.core.model.LyricsShade.label() = when (this) {
    com.spotineil.core.model.LyricsShade.None -> R.string.settings_lyrics_shade_none
    com.spotineil.core.model.LyricsShade.Light -> R.string.settings_lyrics_shade_light
    com.spotineil.core.model.LyricsShade.Medium -> R.string.settings_lyrics_shade_medium
    com.spotineil.core.model.LyricsShade.Dark -> R.string.settings_lyrics_shade_dark
    com.spotineil.core.model.LyricsShade.Solid -> R.string.settings_lyrics_shade_solid
}

private fun com.spotineil.core.model.LyricsLayout.label() = when (this) {
    com.spotineil.core.model.LyricsLayout.Full -> R.string.settings_lyrics_layout_full
    com.spotineil.core.model.LyricsLayout.Focused -> R.string.settings_lyrics_layout_focused
    com.spotineil.core.model.LyricsLayout.CurrentOnly -> R.string.settings_lyrics_layout_current
    com.spotineil.core.model.LyricsLayout.Centered -> R.string.settings_lyrics_layout_centered
    com.spotineil.core.model.LyricsLayout.Karaoke -> R.string.settings_lyrics_layout_karaoke
}

private fun com.spotineil.core.model.LyricsWeight.label() = when (this) {
    com.spotineil.core.model.LyricsWeight.Follow -> R.string.settings_lyrics_font_follow
    com.spotineil.core.model.LyricsWeight.Normal -> R.string.settings_lyrics_weight_normal
    com.spotineil.core.model.LyricsWeight.Bold -> R.string.settings_lyrics_weight_bold
    com.spotineil.core.model.LyricsWeight.ExtraBold -> R.string.settings_lyrics_weight_extra
}

/** A live sample of the lyrics look, right where each choice is made. */
@Composable
private fun LyricsAppearancePreview(appearance: com.spotineil.core.model.LyricsAppearance) {
    val onAccentBg = appearance.background == com.spotineil.core.model.LyricsBackground.Accent
    val active = if (onAccentBg) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        appearance.activeColor.argb?.let { androidx.compose.ui.graphics.Color(it) }
            ?: MaterialTheme.colorScheme.onSurface
    }
    val inactive = if (onAccentBg) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        appearance.inactiveColor.argb?.let { androidx.compose.ui.graphics.Color(it) }
            ?: MaterialTheme.colorScheme.onSurface
    }
    val centered = appearance.layout == com.spotineil.core.model.LyricsLayout.Centered ||
        appearance.layout == com.spotineil.core.model.LyricsLayout.Karaoke
    val scale = appearance.fontScale * if (appearance.layout == com.spotineil.core.model.LyricsLayout.Karaoke) 1.4f else 1f
    val weight = when (appearance.weight) {
        com.spotineil.core.model.LyricsWeight.Follow -> androidx.compose.ui.text.font.FontWeight.ExtraBold
        com.spotineil.core.model.LyricsWeight.Normal -> androidx.compose.ui.text.font.FontWeight.Normal
        com.spotineil.core.model.LyricsWeight.Bold -> androidx.compose.ui.text.font.FontWeight.Bold
        com.spotineil.core.model.LyricsWeight.ExtraBold -> androidx.compose.ui.text.font.FontWeight.ExtraBold
    }
    val bg = when (appearance.background) {
        com.spotineil.core.model.LyricsBackground.Default -> Modifier
        com.spotineil.core.model.LyricsBackground.Solid ->
            Modifier.background(MaterialTheme.colorScheme.surface)
        com.spotineil.core.model.LyricsBackground.Dark ->
            Modifier.background(androidx.compose.ui.graphics.Color(0xFF0A0A0A))
        com.spotineil.core.model.LyricsBackground.Gradient -> Modifier.background(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surface),
            ),
        )
        com.spotineil.core.model.LyricsBackground.Accent ->
            Modifier.background(MaterialTheme.colorScheme.primary)
    }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .then(bg)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PreviewLine(stringResource(R.string.settings_lyrics_preview_prev), inactive.copy(alpha = 0.55f), appearance, centered, scale, weight, active = false)
        PreviewLine(stringResource(R.string.settings_lyrics_preview_current), active, appearance, centered, scale, weight, active = true)
        PreviewLine(stringResource(R.string.settings_lyrics_preview_next), inactive.copy(alpha = 0.35f), appearance, centered, scale, weight, active = false)
    }
}

@Composable
private fun PreviewLine(
    text: String,
    color: androidx.compose.ui.graphics.Color,
    appearance: com.spotineil.core.model.LyricsAppearance,
    centered: Boolean,
    scale: Float,
    weight: androidx.compose.ui.text.font.FontWeight,
    active: Boolean,
) {
    val base = MaterialTheme.typography.headlineSmall
    Column {
        Text(
            text,
            style = base.copy(
                fontFamily = appearance.font?.let {
                    com.spotineil.core.designsystem.theme.appFontFamily(it)
                } ?: base.fontFamily,
                fontSize = base.fontSize * scale,
                fontWeight = weight,
                textAlign = if (centered) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start,
                shadow = if (active && appearance.highlight == com.spotineil.core.model.LyricsHighlight.Glow) {
                    androidx.compose.ui.graphics.Shadow(color = color, offset = androidx.compose.ui.geometry.Offset.Zero, blurRadius = 16f)
                } else null,
            ),
            color = color,
            modifier = Modifier.fillMaxWidth(),
        )
        if (active && appearance.highlight == com.spotineil.core.model.LyricsHighlight.Underline) {
            Box(
                Modifier.fillMaxWidth(0.6f).height(3.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                    .background(color),
            )
        }
    }
}

private fun com.spotineil.core.model.CleanupReminderFrequency.label() = when (this) {
    com.spotineil.core.model.CleanupReminderFrequency.Never -> R.string.settings_cleanup_freq_never
    com.spotineil.core.model.CleanupReminderFrequency.Weekly -> R.string.settings_cleanup_freq_weekly
    com.spotineil.core.model.CleanupReminderFrequency.Monthly -> R.string.settings_cleanup_freq_monthly
}

private fun com.spotineil.core.model.PlayerButtonPreset.label() = when (this) {
    com.spotineil.core.model.PlayerButtonPreset.Minimal -> R.string.settings_pbtn_minimal
    com.spotineil.core.model.PlayerButtonPreset.Standard -> R.string.settings_pbtn_standard
    com.spotineil.core.model.PlayerButtonPreset.Advanced -> R.string.settings_pbtn_advanced
    com.spotineil.core.model.PlayerButtonPreset.Custom -> R.string.settings_pbtn_custom
}

private fun com.spotineil.core.model.PlayerButtonKey.label() = when (this) {
    com.spotineil.core.model.PlayerButtonKey.Shuffle -> R.string.settings_pbtn_shuffle
    com.spotineil.core.model.PlayerButtonKey.Repeat -> R.string.settings_pbtn_repeat
    com.spotineil.core.model.PlayerButtonKey.Like -> R.string.settings_pbtn_like
    com.spotineil.core.model.PlayerButtonKey.Download -> R.string.settings_pbtn_download
    com.spotineil.core.model.PlayerButtonKey.SleepTimer -> R.string.settings_pbtn_sleep
    com.spotineil.core.model.PlayerButtonKey.CarMode -> R.string.settings_pbtn_car
    com.spotineil.core.model.PlayerButtonKey.PartyMode -> R.string.settings_pbtn_party
    com.spotineil.core.model.PlayerButtonKey.Devices -> R.string.settings_pbtn_devices
    com.spotineil.core.model.PlayerButtonKey.Lyrics -> R.string.settings_pbtn_lyrics
    com.spotineil.core.model.PlayerButtonKey.AddToPlaylist -> R.string.settings_pbtn_playlist
    com.spotineil.core.model.PlayerButtonKey.Queue -> R.string.settings_pbtn_queue
}

private fun playerButtonIcon(button: com.spotineil.core.model.PlayerButtonKey): androidx.compose.ui.graphics.vector.ImageVector =
    when (button) {
        com.spotineil.core.model.PlayerButtonKey.Devices -> Icons.Rounded.Devices
        com.spotineil.core.model.PlayerButtonKey.Lyrics -> Icons.Rounded.Lyrics
        com.spotineil.core.model.PlayerButtonKey.AddToPlaylist -> Icons.AutoMirrored.Rounded.PlaylistAdd
        com.spotineil.core.model.PlayerButtonKey.Queue -> Icons.AutoMirrored.Rounded.QueueMusic
        else -> Icons.Rounded.MusicNote
    }

/** A peek at the bottom action row as arranged now (hidden buttons left out). */
@Composable
private fun PlayerButtonsPreview(layout: com.spotineil.core.model.PlayerButtonLayout) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        layout.bottomRowOrder.filter { it !in layout.hidden }.forEach { button ->
            Icon(
                playerButtonIcon(button),
                stringResource(button.label()),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** One root-page category row: icon, title, a line saying what is set inside, and a chevron. */
@Composable
private fun CategoryRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, null) },
        trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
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

private const val SITE_URL = "https://spotineil.vercel.app/"

/** Opens the developer's support page in the browser. Shared with the Support the Developer popup. */
fun openSupportPage(context: Context) {
    openUrl(context, SUPPORT_URL)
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

/** One action in the Background dialog (choose a picture, a video, or remove it). */
@Composable
private fun BackgroundChoice(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        leadingContent = { Icon(icon, null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/**
 * Keeps read access to the picked file after the app restarts, then stores it as the background.
 * The system picker hands out a temporary grant; without this the picture or video would be
 * unreadable on the next start.
 */
private fun keepBackground(context: Context, uri: Uri, isVideo: Boolean, viewModel: SettingsViewModel) {
    runCatching {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    viewModel.setBackground(uri.toString(), isVideo)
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
