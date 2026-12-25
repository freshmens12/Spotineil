package com.spotineil.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.spotineil.core.common.SpotifyAppConfig
import com.spotineil.core.data.repository.BackupRepository
import com.spotineil.core.data.repository.SettingsRepository
import com.spotineil.core.model.AutoBackupPlan
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Automatic local-file backup (Settings → Data → Automatic backup). One inexact alarm
 * (`setAndAllowWhileIdle`, like the listening-goal reminder) writes the normal backup file to the
 * file the person picked, then arms the next one. Alarms do not survive a reboot, so the app
 * re-arms it on every start.
 */
object AutoBackups {
    private const val REQUEST_CODE = 4721
    private const val RETRY_AFTER_MS = 24L * 60 * 60 * 1000

    /** Arms the next backup from [lastRunAtMs] (or one minute from now when never done). */
    fun schedule(context: Context, intervalDays: Int, lastRunAtMs: Long) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        alarm.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            AutoBackupPlan.nextRunAtMs(System.currentTimeMillis(), lastRunAtMs, intervalDays),
            pendingIntent(context),
        )
    }

    /** Arms a backup at an exact time (used for the one-day retry after a failed run). */
    fun scheduleAt(context: Context, triggerAtMs: Long) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent(context))
    }

    fun cancel(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        alarm.cancel(pendingIntent(context))
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, AutoBackupReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    internal const val RETRY_AFTER_FAILURE_MS = RETRY_AFTER_MS
}

/** Writes the backup file, stamps the time and arms the next run. Never crashes on a bad URI. */
class AutoBackupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val entryPoint = EntryPointAccessors.fromApplication(context, AutoBackupEntryPoint::class.java)
                val settingsRepo = entryPoint.settingsRepository()
                val settings = settingsRepo.settings.first()
                if (!settings.autoBackupEnabled) return@launch
                val uri = settings.autoBackupUri
                val now = System.currentTimeMillis()
                val saved = uri != null && runCatching {
                    entryPoint.backupRepository().export(Uri.parse(uri), entryPoint.appConfig().appVersion)
                }.isSuccess
                if (saved) {
                    settingsRepo.setAutoBackupLastAt(now)
                    AutoBackups.schedule(context, settings.autoBackupIntervalDays, now)
                } else {
                    // A failed run (or no file yet) tries again in one day; the old last-run time
                    // stays, so the plan is still past due then.
                    AutoBackups.scheduleAt(context, now + AutoBackups.RETRY_AFTER_FAILURE_MS)
                }
            } catch (_: Exception) {
                // A missed backup is fine; never crash the receiver.
            } finally {
                result.finish()
            }
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AutoBackupEntryPoint {
    fun settingsRepository(): SettingsRepository
    fun backupRepository(): BackupRepository
    fun appConfig(): SpotifyAppConfig
}
