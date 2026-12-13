package com.spotineil.app.ui

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.spotineil.app.R
import androidx.core.app.NotificationManagerCompat
import com.spotineil.core.data.repository.PlayLogRepository
import com.spotineil.core.data.repository.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The daily listening-goal reminder: an inexact alarm at the chosen time (off by default). */
object GoalsReminders {
    internal const val CHANNEL = "listening_goals"
    private const val REQUEST_CODE = 4711

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL,
            context.getString(R.string.goals_reminder_channel),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        manager.createNotificationChannel(channel)
    }

    /** Arms the next reminder for [hour]:[minute] (tomorrow, if today's time already passed). */
    fun schedule(context: Context, hour: Int, minute: Int) {
        ensureChannel(context)
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        alarm.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            nextTriggerMillis(hour, minute),
            pendingIntent(context),
        )
    }

    fun cancel(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        alarm.cancel(pendingIntent(context))
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, GoalsReminderReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    internal fun nextTriggerMillis(hour: Int, minute: Int, now: Calendar = Calendar.getInstance()): Long {
        val trigger = now.clone() as Calendar
        trigger.set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
        trigger.set(Calendar.MINUTE, minute.coerceIn(0, 59))
        trigger.set(Calendar.SECOND, 0)
        trigger.set(Calendar.MILLISECOND, 0)
        if (trigger.timeInMillis <= now.timeInMillis) trigger.add(Calendar.DAY_OF_YEAR, 1)
        return trigger.timeInMillis
    }
}

/** Reads today's minutes and posts the nudge — only while reminders are still turned on. */
class GoalsReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val entryPoint = EntryPointAccessors.fromApplication(context, GoalsEntryPoint::class.java)
                val settings = entryPoint.settingsRepository().settings.first()
                if (settings.goalRemindersEnabled) {
                    GoalsReminders.ensureChannel(context)
                    val todayMinutes = entryPoint.playLogRepository()
                        .dailyMinutes(settings.goalsBaselineEpochMs)
                        .firstOrNull { it.date == LocalDate.now() }?.minutes ?: 0L
                    val reached = todayMinutes >= settings.dailyGoalMinutes
                    val body = if (reached) {
                        context.getString(R.string.goals_reminder_body_done, todayMinutes)
                    } else {
                        context.getString(R.string.goals_reminder_body, todayMinutes, settings.dailyGoalMinutes)
                    }
                    val notification = NotificationCompat.Builder(context, GoalsReminders.CHANNEL)
                        // The monochrome icon: the full-colour launcher icon shows as a white blob up there.
                        .setSmallIcon(R.drawable.ic_launcher_monochrome)
                        .setContentTitle(context.getString(R.string.goals_reminder_title))
                        .setContentText(body)
                        .setAutoCancel(true)
                        .setContentIntent(
                            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { open ->
                                PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE)
                            },
                        )
                        .build()
                    val allowed = androidx.core.content.ContextCompat.checkSelfPermission(
                        context, android.Manifest.permission.POST_NOTIFICATIONS,
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (allowed) runCatching { NotificationManagerCompat.from(context).notify(4712, notification) }
                    GoalsReminders.schedule(context, settings.goalReminderHour, settings.goalReminderMinute)
                }
            } catch (_: Exception) {
                // A missed nudge is fine; the alarm chain stops rather than nagging wrongly.
            } finally {
                result.finish()
            }
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface GoalsEntryPoint {
    fun settingsRepository(): SettingsRepository
    fun playLogRepository(): PlayLogRepository
}
