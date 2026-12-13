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
import com.ai.tinymodels.MainActivity
import com.ai.tinymodels.R
import com.ai.tinymodels.data.discover.DiscoverDigestItem
import com.ai.tinymodels.data.discover.DiscoverDigestTarget
import com.ai.tinymodels.data.discover.DiscoverFeed

internal object DiscoverDigestNotifier {
    const val CHANNEL_ID = "discover_digest"
    private const val NOTIFICATION_ID = 1
    private const val OPEN_ACTION = "com.ai.tinymodels.action.OPEN_DISCOVER_DIGEST"
    private const val FEED = "discover_feed"
    private const val ENTRY_ID = "discover_entry_id"

    fun missingPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED

    fun canPost(context: Context): Boolean {
        if (missingPermission(context) || !NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return false
        }
        return context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun createChannel(context: Context) {
        val localized = notificationContext(context)
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID, localized.getString(R.string.discover_digest_title), NotificationManager.IMPORTANCE_DEFAULT
            )
        )
    }

    /** Opens a paper or post's detail screen; shared by the digest and the Today's top paper widget. */
    internal fun openIntent(context: Context, feed: DiscoverFeed, id: String): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = OPEN_ACTION
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(FEED, feed.name)
            putExtra(ENTRY_ID, id)
        }

    fun target(intent: Intent?): DiscoverDigestTarget? {
        if (intent?.action != OPEN_ACTION) return null
        return DiscoverDigestTarget.restore(intent.getStringExtra(FEED), intent.getStringExtra(ENTRY_ID))
    }

    fun dismiss(context: Context) {
        NotificationManagerCompat.from(context).cancel(CHANNEL_ID, NOTIFICATION_ID)
    }

    @SuppressLint("MissingPermission") // Checked when posting, with a guard for concurrent revocation.
    fun post(context: Context, items: List<DiscoverDigestItem>): Boolean {
        if (!canPost(context)) return false
        val first = items.first()
        val intent = openIntent(context, first.feed, first.entry.id)
        val pending = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val style = NotificationCompat.InboxStyle()
        items.forEach { style.addLine(it.entry.title) }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(notificationContext(context).getString(R.string.discover_digest_title))
            .setContentText(first.entry.title)
            .setStyle(style)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(pending)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(CHANNEL_ID, NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun notificationContext(context: Context): Context =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) context
        else AppLocale.wrapContext(context, AppLocaleStore.currentTag(context))
}
