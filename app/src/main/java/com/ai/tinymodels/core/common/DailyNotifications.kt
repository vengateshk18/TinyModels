package com.ai.tinymodels.core.common

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ai.tinymodels.R

/** One optional daily notification with its own Android channel, so each can be silenced alone. */
internal class DailyChannel(val id: String, private val title: Int) {
    fun create(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(id, localized(context).getString(title), NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    fun canPost(context: Context): Boolean {
        if (missingPermission(context) || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(id)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun dismiss(context: Context) = NotificationManagerCompat.from(context).cancel(id, NOTIFICATION_ID)

    @SuppressLint("MissingPermission") // Checked when posting, with a guard for concurrent revocation.
    fun post(context: Context, open: Intent, build: NotificationCompat.Builder.(Context) -> Unit): Boolean {
        if (!canPost(context)) return false
        val pending = PendingIntent.getActivity(
            context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, id)
            .setSmallIcon(R.drawable.ic_stat_tinymodels)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(pending)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .apply { build(localized(context)) }
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(id, NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    companion object {
        private const val NOTIFICATION_ID = 1

        fun missingPermission(context: Context): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED

        private fun localized(context: Context): Context =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) context
            else AppLocale.wrapContext(context, AppLocaleStore.currentTag(context))
    }
}

/** The evening nudge for a challenge that has not been solved yet. */
internal object DailyChallengeNotifier {
    val channel = DailyChannel("daily_challenge", R.string.daily_challenge_title)

    fun post(context: Context, winIn: Int, streak: Int, open: Intent): Boolean = channel.post(context, open) { text ->
        setContentTitle(
            if (streak >= 2) text.resources.getQuantityString(R.plurals.daily_notification_streak, streak, streak)
            else text.getString(R.string.daily_notification_title)
        )
        setContentText(text.resources.getQuantityString(R.plurals.daily_notification_body, winIn, winIn))
    }
}
