package com.spotineil.core.player.youtube

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Keeps downloads and conversions going when the app isn't on screen or the screen is off: without
 * it Android freezes the app, and converting a video can take many minutes. [YouTubeDownloader]
 * does the work and starts this; it stops by itself when there is nothing left to do.
 *
 * It is started with startService, not startForegroundService: Android only allows either while the
 * app is open, and the second one crashes the app when the notification can't be shown in time.
 */
@AndroidEntryPoint
class DownloadService : Service() {
    @Inject lateinit var downloader: YouTubeDownloader

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var following: Job? = null
    private var awake: PowerManager.WakeLock? = null
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val allowed = runCatching {
            ServiceCompat.startForeground(
                this,
                YouTubeDownloader.NOTIFICATION_ID,
                downloader.progressNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        }.isSuccess
        if (!allowed) {
            // Not now (the app was just closed, or today's time for this is used up): downloads
            // still go on for as long as Android lets the app run.
            finish()
            return START_NOT_STICKY
        }
        running = true
        if (awake == null) {
            awake = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Spotineil:downloads")
                .apply {
                    setReferenceCounted(false)
                    acquire(AWAKE_MS)
                }
        }
        following?.cancel()
        following = scope.launch {
            downloader.tasks.first { list -> list.none { it.isWorking } }
            finish()
        }
        return START_NOT_STICKY
    }

    /** Android 15+: this kind of service may run 6 hours a day, then it must stop right away. */
    override fun onTimeout(startId: Int, fgsType: Int) = finish()

    private fun finish() {
        running = false
        letSleep()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // Downloads waiting for the internet keep their notification.
        downloader.showAgain()
        // Does nothing when it was started again in the meantime: that start comes next.
        stopSelf(lastStartId)
    }

    private fun letSleep() {
        awake?.let { if (it.isHeld) it.release() }
        awake = null
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        letSleep()
        super.onDestroy()
    }

    companion object {
        private const val AWAKE_MS = 6L * 60 * 60 * 1000

        @Volatile private var running = false

        /** Starts it if it isn't running. Returns false when Android doesn't allow that right now. */
        internal fun start(context: Context): Boolean =
            running || runCatching { context.startService(Intent(context, DownloadService::class.java)) }.isSuccess
    }
}
