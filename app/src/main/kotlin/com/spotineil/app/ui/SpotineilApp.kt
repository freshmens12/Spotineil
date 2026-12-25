package com.spotineil.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.spotineil.app.MainUiState
import com.spotineil.app.MainViewModel
import com.spotineil.app.collectAsStateValue
import com.spotineil.app.R
import com.spotineil.app.widget.WidgetLink
import com.spotineil.app.auth.openSpotifyInPlayStore
import com.spotineil.core.model.CoverStyle
import com.spotineil.core.designsystem.theme.LocalBottomContentPadding
import com.spotineil.core.designsystem.theme.LocalGlass
import com.spotineil.core.designsystem.theme.glassPanel
import androidx.compose.foundation.shape.RoundedCornerShape
import com.spotineil.core.designsystem.theme.LocalPipState
import com.spotineil.core.player.PlayerEvent
import com.spotineil.feature.album.albumScreen
import com.spotineil.feature.album.navigateToAlbum
import com.spotineil.feature.artist.artistScreen
import com.spotineil.feature.artist.navigateToArtist
import com.spotineil.feature.home.HomeRoute
import com.spotineil.feature.home.homeScreen
import com.spotineil.feature.library.LibraryCallbacks
import com.spotineil.feature.discover.DiscoverRoute
import com.spotineil.feature.discover.discoverScreen
import com.spotineil.feature.discover.free.FreeHomeTab
import com.spotineil.feature.discover.free.FreeLibraryTab
import com.spotineil.feature.discover.free.FreeNavigation
import com.spotineil.feature.discover.free.SpotifyConnectRoute
import com.spotineil.feature.discover.free.SpotifyConnectScreen
import com.spotineil.feature.discover.free.SpotifyLibraryRoute
import com.spotineil.feature.discover.free.SpotifyPlaylistRoute
import com.spotineil.feature.discover.free.FreeSearchTab
import com.spotineil.feature.discover.free.LikedMediaRoute
import com.spotineil.feature.discover.free.YouTubePlayerRoute
import com.spotineil.feature.discover.free.HistoryRoute
import com.spotineil.feature.discover.free.freeScreens
import com.spotineil.feature.discover.free.toRoute
import androidx.compose.ui.graphics.Brush
import com.spotineil.feature.library.LibraryRoute
import com.spotineil.feature.library.LocalMusicTabRoute
import com.spotineil.feature.library.localMusicTab
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.rounded.Explore
import com.spotineil.feature.library.libraryScreens
import com.spotineil.feature.library.navigateToLikedSongs
import com.spotineil.feature.library.navigateToLocalFiles
import com.spotineil.feature.library.navigateToSmartPlaylist
import com.spotineil.feature.library.navigateToDownloads
import com.spotineil.feature.player.PlayerHost
import com.spotineil.feature.playlist.navigateToPlaylist
import com.spotineil.feature.playlist.playlistScreen
import com.spotineil.feature.profile.navigateToProfile
import com.spotineil.feature.profile.profileScreen
import com.spotineil.feature.search.SearchCallbacks
import com.spotineil.feature.search.SearchRoute
import com.spotineil.feature.search.searchScreen
import com.spotineil.feature.settings.navigateToSettings
import com.spotineil.feature.settings.settingsScreens
import kotlin.reflect.KClass
import kotlinx.coroutines.launch

private data class TopLevel(val route: Any, val routeClass: KClass<*>, val label: Int, val icon: ImageVector, val selectedIcon: ImageVector)

private val discoverTab = TopLevel(DiscoverRoute, DiscoverRoute::class, R.string.nav_discover, Icons.Outlined.Explore, Icons.Rounded.Explore)

/** With a Spotify (Premium developer) login. */
private val spotifyTabs = listOf(
    TopLevel(HomeRoute, HomeRoute::class, R.string.nav_home, Icons.Outlined.Home, Icons.Rounded.Home),
    TopLevel(SearchRoute, SearchRoute::class, R.string.nav_search, Icons.Outlined.Search, Icons.Rounded.Search),
    discoverTab,
    TopLevel(LibraryRoute, LibraryRoute::class, R.string.nav_library, Icons.Outlined.LibraryMusic, Icons.Rounded.LibraryMusic),
)

/** The default app: free music, radio, podcasts and files on the phone — no account. */
private val freeTabs = listOf(
    TopLevel(FreeHomeTab, FreeHomeTab::class, R.string.nav_home, Icons.Outlined.Home, Icons.Rounded.Home),
    TopLevel(FreeSearchTab, FreeSearchTab::class, R.string.nav_search, Icons.Outlined.Search, Icons.Rounded.Search),
    TopLevel(FreeLibraryTab, FreeLibraryTab::class, R.string.nav_library, Icons.Outlined.LibraryMusic, Icons.Rounded.LibraryMusic),
)

/** Bottom bar height above the system navigation insets. */
private val NavBarHeight = 64.dp
private val MiniPlayerHeight = 64.dp

private enum class AppMode { Welcome, Spotify, Free }

@Composable
fun SpotineilApp(isLoggedIn: Boolean, guestMode: Boolean, mainViewModel: MainViewModel) {
    // First launch shows the Welcome screen once; after "Get started" the app opens straight into
    // the free app. (The Spotify mode is only reachable by an existing Spotify login.)
    val mode = when {
        isLoggedIn -> AppMode.Spotify
        guestMode -> AppMode.Free
        else -> AppMode.Welcome
    }
    // A panel ban replaces the whole app (Welcome included) until a later check clears it.
    val ban by mainViewModel.ban.collectAsStateWithLifecycle()
    val accountEmail by mainViewModel.accountEmail.collectAsStateWithLifecycle()
    if (ban != null) {
        BannedScreen(deviceId = mainViewModel.deviceId, email = accountEmail, supportUrl = ban?.supportUrl)
        return
    }
    // Launch dialogs sit above the app; the Support the Developer popup waits while one is up.
    val crashLogsOn = (mainViewModel.uiState.collectAsStateValue() as? MainUiState.Ready)?.settings?.crashLogsEnabled == true
    val updateShowing = UpdateDialog()
    val crashShowing = CrashReportDialog(enabled = crashLogsOn)
    val oldAppShowing = OldAppDialog(enabled = !crashShowing)
    val whatsNewShowing = WhatsNewDialog(enabled = !crashShowing && !oldAppShowing)
    val launchDialogShowing = updateShowing || crashShowing || oldAppShowing || whatsNewShowing
    AnimatedContent(mode, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "auth") { m ->
        when (m) {
            AppMode.Spotify -> MainShell(mainViewModel, free = false, launchDialogShowing = launchDialogShowing)
            AppMode.Free -> MainShell(mainViewModel, free = true, launchDialogShowing = launchDialogShowing)
            AppMode.Welcome -> {
                var connecting by rememberSaveable { mutableStateOf(false) }
                val context = LocalContext.current
                val googleSigningIn by mainViewModel.googleSigningIn.collectAsStateWithLifecycle()
                androidx.activity.compose.BackHandler(enabled = connecting) { connecting = false }
                if (connecting) {
                    SpotifyConnectScreen(onDone = { connecting = false; mainViewModel.finishWelcome() }, onBack = { connecting = false })
                } else {
                    WelcomeScreen(
                        onGetStarted = { mainViewModel.finishWelcome() },
                        onConnectSpotify = { connecting = true },
                        onSignInGoogle = if (mainViewModel.canSignInWithGoogle) {
                            {
                                mainViewModel.signInWithGoogle(context) { message ->
                                    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                                }
                            }
                        } else {
                            null
                        },
                        googleSigningIn = googleSigningIn,
                    )
                }
            }
        }
    }
}

@Composable
private fun MainShell(mainViewModel: MainViewModel, free: Boolean, launchDialogShowing: Boolean = false) {
    val tabs = if (free) freeTabs else spotifyTabs
    val navController = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val inPip = LocalPipState.current.isInPip
    val supportPrompt by mainViewModel.supportPrompt.collectAsStateWithLifecycle()
    val hasTrack by mainViewModel.hasTrack.collectAsStateWithLifecycle()
    var playerExpanded by rememberSaveable { mutableStateOf(false) }
    // The lyric line on YouTube's Now playing was tapped: open the full player on its lyrics.
    var lyricsRequested by remember { mutableStateOf(false) }
    val openLyrics = remember { { lyricsRequested = true; playerExpanded = true } }
    val showMessage: (String) -> Unit = { msg -> scope.launch { snackbar.showSnackbar(msg) } }

    // Opened with no connection: say so and show what still plays. It closes by itself when the
    // phone comes back online, and "Check again" looks right away.
    var retryKey by remember { mutableIntStateOf(0) }
    val online = rememberOnline(retryKey)
    var offlineOpen by rememberSaveable { mutableStateOf(!online) }
    LaunchedEffect(online) { if (online) offlineOpen = false }

    // Media notification for local playback (Android 13+).
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val msgPremium = stringResource(R.string.event_premium_required)
    val msgNoDevice = stringResource(R.string.event_no_device)
    val msgNotInstalled = stringResource(R.string.event_spotify_missing)
    val msgNotLoggedIn = stringResource(R.string.event_spotify_logged_out)
    val msgGeneric = stringResource(R.string.event_error)
    val actionGet = stringResource(R.string.event_get_spotify)
    LaunchedEffect(Unit) {
        mainViewModel.playerEvents.collect { event ->
            when (event) {
                PlayerEvent.PremiumRequired -> snackbar.showSnackbar(msgPremium)
                PlayerEvent.NoActiveDevice -> snackbar.showSnackbar(msgNoDevice)
                PlayerEvent.SpotifyNotLoggedIn -> snackbar.showSnackbar(msgNotLoggedIn)
                PlayerEvent.SpotifyNotInstalled -> {
                    if (snackbar.showSnackbar(msgNotInstalled, actionGet) == SnackbarResult.ActionPerformed) {
                        openSpotifyInPlayStore(context)
                    }
                }
                is PlayerEvent.Error -> snackbar.showSnackbar(event.message ?: msgGeneric)
            }
        }
    }

    val shellSettings = (mainViewModel.uiState.collectAsStateValue() as? MainUiState.Ready)?.settings
    val immersiveCover = shellSettings?.coverStyle == CoverStyle.Immersive
    // In Immersive a song opens the one full player (the same screen the mini player expands to),
    // never the YouTube player screen, so both ways of opening a player look exactly the same.
    val openYouTubePlayer: () -> Unit = remember(navController, immersiveCover) {
        {
            if (immersiveCover) {
                playerExpanded = true
            } else {
                navController.navigate(YouTubePlayerRoute) { launchSingleTop = true }
            }
        }
    }
    val openYouTubePlayerNow by rememberUpdatedState(openYouTubePlayer)

    // A home-screen widget asked for a screen (only the free app has these screens).
    LaunchedEffect(navController, free) {
        if (!free) return@LaunchedEffect
        mainViewModel.openRequests.collect { destination ->
            when {
                destination.startsWith("artist:") ->
                    navController.navigate(
                        com.spotineil.feature.discover.free.YtArtistRoute(destination.removePrefix("artist:")),
                    ) { launchSingleTop = true }
                destination == WidgetLink.SEARCH -> navController.switchTab(FreeSearchTab)
                destination == WidgetLink.LIBRARY -> navController.switchTab(FreeLibraryTab)
                destination == WidgetLink.LIKED -> navController.navigate(LikedMediaRoute) { launchSingleTop = true }
                destination == WidgetLink.HISTORY -> navController.navigate(HistoryRoute) { launchSingleTop = true }
                destination == WidgetLink.DOWNLOADS -> navController.navigateToDownloads()
                destination == WidgetLink.WRAPPED ->
                    navController.navigate(com.spotineil.feature.discover.free.WrappedRoute) { launchSingleTop = true }
                destination == WidgetLink.PLAYER -> openYouTubePlayerNow()
                destination == WidgetLink.EXPAND -> playerExpanded = true
            }
        }
    }

    val navInsets = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // The full player screen already shows the song, so the mini player is hidden there.
    val currentEntry by navController.currentBackStackEntryAsState()
    val onFullPlayer = currentEntry?.destination?.hasRoute(YouTubePlayerRoute::class) == true
    val onParty = currentEntry?.destination?.hasRoute(com.spotineil.feature.discover.free.PartyRoute::class) == true
    // Settings and its Account page must never sit under a restored or pending full-player
    // overlay: close that overlay when Settings opens, so the page shows on the first attempt.
    val onSettingsRoute = currentEntry?.destination?.hasRoute(com.spotineil.feature.settings.SettingsRoute::class) == true
    LaunchedEffect(onSettingsRoute) { if (onSettingsRoute) playerExpanded = false }
    val showMini = hasTrack && !onFullPlayer && !onParty
    // Safety net: the YouTube player screen is already open while the style is Immersive (the
    // style was picked on that screen, or a back stack was restored) — close it and show the one
    // full player instead, so Immersive never shows two different players.
    LaunchedEffect(onFullPlayer, immersiveCover) {
        if (onFullPlayer && immersiveCover) {
            playerExpanded = true
            navController.popBackStack()
        }
    }
    // A floating mini player (Settings → Music Player Display) takes no docked space, so the
    // lists do not keep reserving room for a bar that is not there.
    val miniDisplay = shellSettings?.miniPlayerDisplay
    val floatingMini = miniDisplay != null && miniDisplay != com.spotineil.core.model.MiniPlayerDisplay.Bottom
    // Arm (or disarm) the daily listening-goal reminder whenever its settings change.
    LaunchedEffect(
        shellSettings?.goalsEnabled,
        shellSettings?.goalRemindersEnabled,
        shellSettings?.goalReminderHour,
        shellSettings?.goalReminderMinute,
    ) {
        val current = shellSettings ?: return@LaunchedEffect
        if (current.goalsEnabled && current.goalRemindersEnabled) {
            GoalsReminders.schedule(context, current.goalReminderHour, current.goalReminderMinute)
        } else {
            GoalsReminders.cancel(context)
        }
    }
    val bottomPadding = NavBarHeight + navInsets + if (showMini && !floatingMini) MiniPlayerHeight else 0.dp
    // One song menu for every list (long press on a song).
    var songMenu by remember { mutableStateOf<com.spotineil.core.model.PlayableMedia?>(null) }
    var songMenuDownload by remember { mutableStateOf<(() -> Unit)?>(null) }
    songMenu?.let { m ->
        com.spotineil.core.ui.SongActionsSheet(
            m,
            onDismiss = { songMenu = null; songMenuDownload = null },
            onDownload = songMenuDownload,
            onMessage = showMessage,
            onGoToArtist = { navController.navigate(com.spotineil.feature.discover.free.YtArtistRoute(it)) },
        )
    }

    // Support the Developer popup: show only on a calm screen, never over the full player
    // (Immersive, full-screen lyrics, video), Listen Party, PiP, offline screen, song menu or
    // launch dialogs. If the threshold is reached inside one of those, it waits until the person
    // returns to a suitable screen.
    val supportPromptEligible = supportPrompt.isEligible()
    val supportPromptAllowed = !playerExpanded && !onFullPlayer && !onParty && !inPip &&
        !offlineOpen && songMenu == null && !launchDialogShowing
    var supportPromptVisible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(supportPromptEligible, supportPromptAllowed) {
        if (supportPromptAllowed && supportPromptEligible && !supportPromptVisible) {
            supportPromptVisible = true
            mainViewModel.markSupportPromptShown()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = bottomPadding)) },
            contentWindowInsets = WindowInsets(0),
        ) { _ ->
            CompositionLocalProvider(
                LocalBottomContentPadding provides bottomPadding,
                com.spotineil.core.ui.LocalMusicVideos provides (com.spotineil.core.ui.LocalMusicVideos.current && !playerExpanded),
                com.spotineil.core.ui.LocalSongMenu provides { songMenuDownload = null; songMenu = it },
                com.spotineil.core.ui.LocalSongMenuWithDownload provides { media, download -> songMenuDownload = download; songMenu = media },
            ) {
                AppNavHost(navController, showMessage, startDestination = tabs.first().route, onOpenLyrics = openLyrics, onOpenPlayer = openYouTubePlayer)
            }
        }
        // In the floating PiP window only the YouTube video is shown: no bar, mini player or sheets.
        // Listen Party is a full screen of its own, with its own controls and code.
        if (!LocalPipState.current.isInPip && !onParty) {
            BottomBar(navController, tabs, Modifier.align(Alignment.BottomCenter))
            if (!onFullPlayer || playerExpanded) PlayerHost(
                expanded = playerExpanded,
                onExpandedChange = { playerExpanded = it },
                onArtistClick = { navController.navigateToArtist(it) },
                onAlbumClick = { navController.navigateToAlbum(it) },
                miniPlayerModifier = Modifier.navigationBarsPadding().padding(bottom = NavBarHeight + 2.dp),
                floatingBottomReserve = NavBarHeight + navInsets + 4.dp,
                openLyrics = lyricsRequested,
                onLyricsOpened = { lyricsRequested = false },
            )
        }
        if (offlineOpen && !inPip) {
            OfflineScreen(onDismiss = { offlineOpen = false }, onRetry = { retryKey++ })
        }
        if (supportPromptVisible) {
            SupportDeveloperDialog(
                onSupport = {
                    supportPromptVisible = false
                    mainViewModel.markSupportOpened()
                    com.spotineil.feature.settings.openSupportPage(context)
                },
                onDismiss = {
                    supportPromptVisible = false
                    mainViewModel.dismissSupportPrompt()
                },
            )
        }
    }
    // While a screen transition is still playing (two entries are visible), ignore a Back
    // press: popping then can leave the NavHost blank or pop the screen underneath too.
    // Composed after the NavHost, so this callback runs before its Back handler.
    val visibleEntries by navController.visibleEntries.collectAsStateWithLifecycle()
    androidx.activity.compose.BackHandler(enabled = visibleEntries.size > 1) { }
}

/** Home / Search / Library over a fade-to-black gradient, so content scrolls softly underneath. */
@Composable
private fun BottomBar(navController: NavHostController, tabs: List<TopLevel>, modifier: Modifier = Modifier) {
    val backStack by navController.currentBackStackEntryAsState()
    val visibleEntries by navController.visibleEntries.collectAsStateWithLifecycle()
    val destination = backStack?.destination
    val background = MaterialTheme.colorScheme.background
    val glass = LocalGlass.current
    Row(
        if (glass) {
            // A floating frosted bar instead of the fade-out gradient.
            modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(NavBarHeight)
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .glassPanel(RoundedCornerShape(28.dp), fill = 0.10f, scrim = 0.94f)
                .selectableGroup()
        } else {
            modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(background.copy(alpha = 0f), background.copy(alpha = 0.92f), background)))
                .navigationBarsPadding()
                .height(NavBarHeight)
                .selectableGroup()
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { item ->
            val selected = destination?.hierarchy?.any { it.hasRoute(item.routeClass) } == true
            val color by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "tabColor",
            )
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        onClick = {
                            // A tab tap during a screen transition can leave the NavHost blank;
                            // wait until the current screen is settled.
                            if (visibleEntries.size <= 1 && backStack?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(if (selected) item.selectedIcon else item.icon, null, tint = color, modifier = Modifier.size(26.dp))
                Text(
                    stringResource(item.label),
                    style = MaterialTheme.typography.labelSmall,
                    color = color,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun AppNavHost(navController: NavHostController, onMessage: (String) -> Unit, startDestination: Any, onOpenLyrics: () -> Unit = {}, onOpenPlayer: (() -> Unit)? = null) {
    val back: () -> Unit = { navController.popBackStack() }
    val toArtist: (String) -> Unit = { navController.navigateToArtist(it) }
    val toAlbum: (String) -> Unit = { navController.navigateToAlbum(it) }
    val toPlaylist: (String) -> Unit = { navController.navigateToPlaylist(it) }
    val freeNav = remember(navController, onMessage, onOpenPlayer) {
        FreeNavigation(
            onPodcast = { navController.navigate(it.toRoute()) },
            onCollection = { navController.navigate(it.toRoute()) },
            onBrowse = { navController.navigate(it) },
            onLikedSongs = { navController.navigate(LikedMediaRoute) },
            onHistory = { navController.navigate(HistoryRoute) },
            onYouTubePlayer = onOpenPlayer ?: { navController.navigate(YouTubePlayerRoute) { launchSingleTop = true } },
            onLocalMusic = { navController.navigateToLocalFiles() },
            onDownloads = { navController.navigateToDownloads() },
            onUserPlaylist = { navController.navigate(com.spotineil.feature.discover.free.UserPlaylistRoute(it)) },
            onArtist = { name, id, image -> navController.navigate(com.spotineil.feature.discover.free.YtArtistRoute(name, id, image)) },
            onYtCollection = { id, title, subtitle, image -> navController.navigate(com.spotineil.feature.discover.free.YtCollectionRoute(id, title, subtitle, image)) },
            onMood = { navController.navigate(com.spotineil.feature.discover.free.MoodRoute(it.title, it.browseId, it.params)) },
            onWrapped = { navController.navigate(com.spotineil.feature.discover.free.WrappedRoute) },
            onListeningMap = { navController.navigate(com.spotineil.feature.discover.free.ListeningMapRoute) },
            onListeningTimeline = { navController.navigate(com.spotineil.feature.discover.free.ListeningTimelineRoute) { launchSingleTop = true } },
            onSpotify = { navController.navigate(SpotifyLibraryRoute) },
            onSpotifyConnect = { navController.navigate(SpotifyConnectRoute) },
            onSpotifyPlaylist = { id, name -> navController.navigate(SpotifyPlaylistRoute(id, name)) },
            onSettings = { navController.navigateToSettings() },
            onBack = back,
            onMessage = onMessage,
            onLyrics = onOpenLyrics,
            onNotifications = { navController.navigate(com.spotineil.feature.discover.free.NotificationsRoute) { launchSingleTop = true } },
            onParty = { navController.navigate(com.spotineil.feature.discover.free.PartyRoute) { launchSingleTop = true } },
            onSmartPlaylists = { navController.navigate(com.spotineil.feature.discover.free.FreeSmartPlaylistsRoute) },
            onSmartPlaylist = { id -> navController.navigate(com.spotineil.feature.discover.free.FreeSmartPlaylistRoute(id)) },
            onLyricsSearch = { navController.navigate(com.spotineil.feature.discover.free.LyricsSearchRoute) { launchSingleTop = true } },
            onFollowedArtists = { navController.navigate(com.spotineil.feature.discover.free.FollowedArtistsRoute) { launchSingleTop = true } },
            onOnThisDay = { navController.navigate(com.spotineil.feature.discover.free.OnThisDayRoute) { launchSingleTop = true } },
        )
    }

    NavHost(navController, startDestination = startDestination, modifier = Modifier.fillMaxSize()) {
        freeScreens(freeNav)
        discoverScreen(onSettingsClick = { navController.navigateToSettings() }, onMessage = onMessage)
        localMusicTab()
        homeScreen(
            onArtistClick = toArtist,
            onAlbumClick = toAlbum,
            onPlaylistClick = toPlaylist,
            onLikedSongsClick = { navController.navigateToLikedSongs() },
            onProfileClick = { navController.navigateToProfile() },
            onSettingsClick = { navController.navigateToSettings() },
        )
        searchScreen(SearchCallbacks(toArtist, toAlbum, toPlaylist, onMessage))
        libraryScreens(
            LibraryCallbacks(
                onPlaylistClick = toPlaylist,
                onAlbumClick = toAlbum,
                onArtistClick = toArtist,
                onLikedSongsClick = { navController.navigateToLikedSongs() },
                onLocalFilesClick = { navController.navigateToLocalFiles() },
                onMessage = onMessage,
                onSmartPlaylistClick = { navController.navigateToSmartPlaylist(it) },
            ),
            onBack = back,
        )
        albumScreen(back, toArtist, toAlbum, onMessage)
        artistScreen(back, toArtist, toAlbum, onMessage)
        playlistScreen(back, toArtist, toAlbum, onOwnerClick = { navController.navigateToProfile(it) }, onMessage)
        profileScreen(back, toArtist)
        settingsScreens(
            navController,
            onMessage,
            onSpotifyConnect = { navController.navigate(SpotifyConnectRoute) },
            onSpotifyLibrary = { navController.navigate(SpotifyLibraryRoute) },
            onOpenTimeline = { navController.navigate(com.spotineil.feature.discover.free.ListeningTimelineRoute) { launchSingleTop = true } },
        )
    }
}

/** Same as tapping the tab in the bottom bar. */
private fun NavHostController.switchTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
