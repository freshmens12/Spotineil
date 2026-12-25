package com.spotineil.app

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.ContextCompat
import com.spotineil.core.designsystem.theme.LocalPipState
import com.spotineil.core.designsystem.theme.PipState
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.spotineil.app.ui.AppBackground
import com.spotineil.app.ui.SpotineilApp
import com.spotineil.app.widget.WidgetLink
import com.spotineil.core.designsystem.theme.SpotineilTheme
import com.spotineil.core.model.AppLanguage
import com.spotineil.core.player.PlaybackController
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var playbackController: PlaybackController
    @Inject lateinit var panelSync: PanelSync

    private val viewModel: MainViewModel by viewModels()

    /** Picture-in-picture for YouTube's player (the only source that can't play in the background). */
    private val pip = PipState()

    private val pipActions = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_PIP_PLAY_PAUSE -> pip.onPlayPause()
                ACTION_PIP_NEXT -> pip.onNext()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        splash.setKeepOnScreenCondition { viewModel.uiState.value is MainUiState.Loading }

        addOnPictureInPictureModeChangedListener { info ->
            pip.isInPip = info.isInPictureInPictureMode
        }
        ContextCompat.registerReceiver(
            this,
            pipActions,
            IntentFilter().apply { addAction(ACTION_PIP_PLAY_PAUSE); addAction(ACTION_PIP_NEXT) },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        // Keep the PiP window's settings (auto-enter, ⏯ / ⏭) in sync with the YouTube screen.
        lifecycleScope.launch {
            snapshotFlow { Triple(pip.eligible, pip.isPlaying, pip.hasNext) }
                .distinctUntilChanged()
                .collect { runCatching { setPictureInPictureParams(pipParams()) } }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiState.filterIsInstance<MainUiState.Ready>()
                    .map { it.settings.language }
                    .distinctUntilChanged()
                    .collect(::applyLanguage)
            }
        }

        // Not again after the system re-created the activity: that intent was already handled.
        if (savedInstanceState == null) {
            handleWidgetIntent(intent)
            handlePanelIntent(intent)
            handleSharedIntent(intent)
        }

        setContent {
            val state = viewModel.uiState.collectAsStateValue()
            val ready = state as? MainUiState.Ready
            val settings = ready?.settings
            val context = androidx.compose.ui.platform.LocalContext.current
            SpotineilTheme(
                themeMode = settings?.themeMode ?: com.spotineil.core.model.ThemeMode.Dark,
                accent = settings?.accent ?: com.spotineil.core.model.AccentColor.Green,
                dataSaver = settings?.dataSaver ?: false,
                useSystemColors = settings?.useSystemColors ?: false,
                font = settings?.font ?: com.spotineil.core.model.AppFont.Manrope,
                textSize = settings?.textSize ?: com.spotineil.core.model.TextSize.Normal,
                textColor = settings?.textColor ?: com.spotineil.core.model.TextColor.Default,
                customBackground = settings?.backgroundUri != null,
                reduceMotion = settings?.reduceMotion == true || systemAnimationsOff(context),
            ) {
                AppBackground(
                    uri = settings?.backgroundUri,
                    isVideo = settings?.backgroundIsVideo == true,
                    themeMode = settings?.themeMode ?: com.spotineil.core.model.ThemeMode.Dark,
                ) {
                    // Root Surface gives every screen (incl. login, outside any Scaffold) the theme's
                    // background and onBackground content color.
                    androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                        if (ready != null) {
                            CompositionLocalProvider(
                                LocalPipState provides pip,
                                com.spotineil.core.ui.LocalCoverStyle provides ready.settings.coverStyle,
                                com.spotineil.core.ui.LocalMusicVideos provides true,
                                com.spotineil.core.ui.LocalAnimatedArtwork provides (ready.settings.animatedArtwork && !ready.settings.dataSaver),
                                com.spotineil.core.ui.LocalVisualizerEnabled provides ready.settings.visualizerEnabled,
                                com.spotineil.core.ui.LocalVisualizerStyle provides ready.settings.visualizerStyle,
                            ) {
                                SpotineilApp(isLoggedIn = ready.isLoggedIn, guestMode = ready.settings.guestMode, mainViewModel = viewModel)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetIntent(intent)
        handlePanelIntent(intent)
        handleSharedIntent(intent)
    }

    /**
     * The browser came back from "Sign in with Google": the panel put a one-time code on the link.
     * The account is then kept on the phone and shown in Settings.
     */
    private fun handlePanelIntent(intent: Intent?) {
        val data = intent?.data ?: return
        val appLink = data.scheme == "https" && data.host == "spotineil.vercel.app" &&
            data.path == "/api/v1/auth/app"
        if (data.scheme != "spotineil" || data.host != "panel") {
            if (!appLink) return
        }
        intent.data = null
        val code = data.getQueryParameter("code")
        if (code == null) {
            android.widget.Toast.makeText(this, getString(R.string.panel_sign_in_failed), android.widget.Toast.LENGTH_LONG).show()
        } else {
            lifecycleScope.launch {
                val account = panelSync.completeLogin(code)
                if (account != null) viewModel.finishWelcome()
                android.widget.Toast.makeText(
                    this@MainActivity,
                    if (account != null) getString(R.string.panel_sign_in_done, account.email)
                    else getString(R.string.panel_sign_in_failed),
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    /**
     * A YouTube link was tapped (browser) or shared to Spotineil: play it here, audio-only.
     * Anything that is not a YouTube link (the panel link above, widget taps) is left alone.
     */
    private fun handleSharedIntent(intent: Intent?) {
        val intent = intent ?: return
        val raw = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        val link = YouTubeLinks.parse(raw) ?: return
        intent.data = null
        intent.removeExtra(Intent.EXTRA_TEXT)
        viewModel.openYouTubeLink(link) { ok ->
            if (!ok) {
                android.widget.Toast.makeText(this, getString(R.string.shared_link_failed), android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    /** A home-screen widget button asked to open a screen (see WidgetLink). */
    private fun handleWidgetIntent(intent: Intent?) {
        val destination = intent?.getStringExtra(WidgetLink.EXTRA_OPEN) ?: return
        intent.removeExtra(WidgetLink.EXTRA_OPEN)
        viewModel.openFromWidget(destination)
    }

    /** Android 10–11: no auto-enter, so enter PiP manually when the user presses Home / Recents. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (pip.eligible && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            runCatching { enterPictureInPictureMode(pipParams()) }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipActions) }
        super.onDestroy()
    }

    private fun pipParams(): PictureInPictureParams {
        fun action(icon: Int, title: String, action: String, code: Int, enabled: Boolean = true) = RemoteAction(
            Icon.createWithResource(this, icon),
            title,
            title,
            PendingIntent.getBroadcast(
                this, code, Intent(action).setPackage(packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        ).apply { isEnabled = enabled }
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setActions(
                listOf(
                    if (pip.isPlaying) {
                        action(android.R.drawable.ic_media_pause, getString(R.string.pip_pause), ACTION_PIP_PLAY_PAUSE, 1)
                    } else {
                        action(android.R.drawable.ic_media_play, getString(R.string.pip_play), ACTION_PIP_PLAY_PAUSE, 1)
                    },
                    action(android.R.drawable.ic_media_next, getString(R.string.pip_next), ACTION_PIP_NEXT, 2, enabled = pip.hasNext),
                ),
            )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(pip.eligible).setSeamlessResizeEnabled(false)
        }
        return builder.build()
    }

    override fun onStart() {
        super.onStart()
        // Connect to the Spotify app (App Remote) while we're visible; it shows Spotify's own
        // authorization UI the first time.
        if (viewModel.isLoggedInNow()) playbackController.connectSpotify(this)
    }

    private fun applyLanguage(language: AppLanguage) {
        val desired = if (language == AppLanguage.System) LocaleListCompat.getEmptyLocaleList()
        else LocaleListCompat.forLanguageTags(language.tag)
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != desired.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(desired)
        }
    }
}

/** True when the phone's Developer options → "Remove animations" is on. */
private fun systemAnimationsOff(context: Context): Boolean = runCatching {
    android.provider.Settings.Global.getFloat(
        context.contentResolver,
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
}.getOrDefault(false)

private const val ACTION_PIP_PLAY_PAUSE = "com.spotineil.app.PIP_PLAY_PAUSE"
private const val ACTION_PIP_NEXT = "com.spotineil.app.PIP_NEXT"
