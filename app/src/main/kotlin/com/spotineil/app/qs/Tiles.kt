package com.spotineil.app.qs

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.spotineil.app.MainActivity
import com.spotineil.app.R
import com.spotineil.app.widget.WidgetLink
import com.spotineil.core.common.BanGate
import com.spotineil.core.data.repository.LikedMediaRepository
import com.spotineil.core.player.PlaybackController
import com.spotineil.core.player.SleepTimerState
import com.spotineil.core.player.local.PartyGate
import com.spotineil.core.player.nextSleepTileOption
import com.spotineil.feature.discover.free.FreePlayer
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The app's singletons, read from a Quick Settings tile (a plain Service, not Hilt-injected). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface TileEntryPoint {
    fun playbackController(): PlaybackController
    fun freePlayer(): FreePlayer
    fun liked(): LikedMediaRepository
}

internal fun TileService.tileServices(): TileEntryPoint =
    EntryPointAccessors.fromApplication(applicationContext, TileEntryPoint::class.java)

/** Base for the three tiles: shared scope, label/state/subtitle update and cleanup. */
abstract class SpotineilTile : TileService() {

    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    protected val handler = Handler(Looper.getMainLooper())

    /** Reads the current state and writes it on the tile. */
    protected abstract fun refresh()

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        super.onDestroy()
    }

    protected fun show(active: Boolean, labelRes: Int, subtitle: String) {
        qsTile?.apply {
            label = getString(labelRes)
            state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            this.subtitle = subtitle
            updateTile()
        }
    }

    /**
     * Opens Spotineil from a tile. [destination] is one of [WidgetLink]; null just opens the app.
     * Tiles must go through startActivityAndCollapse (background activity starts are blocked).
     */
    @SuppressLint("StartActivityAndCollapseDeprecated")
    protected fun openAppFromTile(destination: String?) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (destination != null) {
                putExtra(WidgetLink.EXTRA_OPEN, destination)
                data = Uri.parse("spotineil://tile/$destination")
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            startActivityAndCollapse(pending)
        } else {
            startActivityAndCollapse(intent)
        }
    }
}

/**
 * Shuffle Liked: starts Liked Songs shuffled right away, without opening the app. With no liked
 * songs it opens Liked Songs; while banned it opens the app; while party mode is locked it opens
 * the player.
 */
class ShuffleLikedTile : SpotineilTile() {

    override fun refresh() {
        val playing = tileServices().playbackController().state.value.isPlaying
        show(
            active = playing,
            labelRes = R.string.qs_shuffle_liked,
            subtitle = getString(if (playing) R.string.qs_shuffle_playing else R.string.qs_shuffle_tap),
        )
    }

    override fun onClick() {
        super.onClick()
        when {
            BanGate.banned.value -> openAppFromTile(null)
            PartyGate.locked.value -> openAppFromTile(WidgetLink.PLAYER)
            else -> scope.launch {
                val liked = tileServices().liked().liked.first()
                if (liked.isEmpty()) {
                    openAppFromTile(WidgetLink.LIKED)
                } else {
                    tileServices().freePlayer().playMixed(liked.shuffled(), 0)
                    // The player starts and reports playing a moment later; show the active state then.
                    for (delayMs in longArrayOf(600, 1_600, 3_200, 5_000)) {
                        handler.postDelayed({ runCatching { refresh() } }, delayMs)
                    }
                }
                runCatching { refresh() }
            }
        }
    }
}

/**
 * Sleep timer: taps go Off → 15 min → 30 min → 60 min → End of track → Off, the same timer as
 * the player's sleep sheet shows. No song needs to be playing.
 */
class SleepTimerTile : SpotineilTile() {

    private val tick = object : Runnable {
        override fun run() {
            runCatching { refresh() }
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun refresh() {
        val timer = tileServices().playbackController().sleepTimer.value
        show(active = timer.isActive, labelRes = R.string.qs_sleep_timer, subtitle = subtitleFor(timer))
    }

    private fun subtitleFor(timer: SleepTimerState): String = when {
        timer.endOfTrack -> getString(R.string.qs_sleep_end_of_track)
        timer.endsAtMs != null -> {
            val minutesLeft = ((timer.endsAtMs!! - System.currentTimeMillis()) / 60_000).coerceAtLeast(0) + 1
            getString(R.string.qs_sleep_min_left, minutesLeft.toInt())
        }
        else -> getString(R.string.qs_sleep_off)
    }

    override fun onStartListening() {
        super.onStartListening()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, TICK_MS)
    }

    override fun onStopListening() {
        handler.removeCallbacks(tick)
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val controller = tileServices().playbackController()
        controller.setSleepTimer(nextSleepTileOption(controller.sleepTimer.value))
        // The controller applies the timer on its own scope, so read it again in a moment.
        for (delayMs in longArrayOf(150, 600, 1_500)) {
            handler.postDelayed({ runCatching { refresh() } }, delayMs)
        }
    }

    private companion object {
        const val TICK_MS = 30_000L
    }
}

/**
 * Party mode: opens the player and asks it to start party mode (the passcode dialog lives in the
 * app, so a tile cannot start it by itself). Shows Locked while party mode is locked.
 */
class PartyModeTile : SpotineilTile() {

    override fun refresh() {
        val locked = PartyGate.locked.value
        show(
            active = locked,
            labelRes = R.string.qs_party_mode,
            subtitle = getString(if (locked) R.string.qs_party_locked else R.string.qs_party_start),
        )
    }

    override fun onClick() {
        super.onClick()
        if (BanGate.banned.value) {
            openAppFromTile(null)
        } else {
            openAppFromTile(WidgetLink.PARTY_MODE)
        }
    }
}
