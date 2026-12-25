package com.spotineil.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.spotineil.core.data.repository.FollowedArtistsRepository
import com.spotineil.core.model.nextReleaseCheckAtMs
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** The daily new-release check for followed artists: one inexact alarm at 09:00 while any is followed. */
object NewReleases {
    internal const val CHANNEL = "new_releases"
    private const val REQUEST_CODE = 4722

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL,
            context.getString(R.string.new_releases_channel),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        manager.createNotificationChannel(channel)
    }

    /** Arms the next check at the next local 09:00 (tomorrow when it already passed). */
    fun schedule(context: Context) {
        ensureChannel(context)
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        alarm.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            nextReleaseCheckAtMs(System.currentTimeMillis()),
            pendingIntent(context),
        )
    }

    fun cancel(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        alarm.cancel(pendingIntent(context))
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, NewReleaseReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** Checks followed artists for new albums or singles and posts one notification when any are found. */
class NewReleaseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val entryPoint = EntryPointAccessors.fromApplication(context, NewReleaseEntryPoint::class.java)
                val repository = entryPoint.followedArtistsRepository()
                if (repository.followed.first().isEmpty()) return@launch
                val found = runCatching { repository.refresh() }.getOrDefault(emptyList())
                if (found.isNotEmpty()) post(context, found)
            } catch (_: Exception) {
                // A missed check is fine; the next alarm tries again.
            } finally {
                runCatching {
                    val entryPoint = EntryPointAccessors.fromApplication(context, NewReleaseEntryPoint::class.java)
                    val repository = entryPoint.followedArtistsRepository()
                    if (repository.followed.first().isNotEmpty()) NewReleases.schedule(context)
                    else NewReleases.cancel(context)
                }
                result.finish()
            }
        }
    }

    private fun post(context: Context, found: List<com.spotineil.core.model.NewRelease>) {
        NewReleases.ensureChannel(context)
        val first = found.first()
        val body = if (found.size == 1) {
            context.getString(R.string.new_release_body_one, first.artist, first.title)
        } else {
            context.getString(R.string.new_release_body, found.size)
        }
        val notification = NotificationCompat.Builder(context, NewReleases.CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(context.getString(R.string.new_release_title))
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
        if (allowed) runCatching { NotificationManagerCompat.from(context).notify(NOTIFY_ID, notification) }
    }

    private companion object {
        const val NOTIFY_ID = 4723
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface NewReleaseEntryPoint {
    fun followedArtistsRepository(): FollowedArtistsRepository
}
