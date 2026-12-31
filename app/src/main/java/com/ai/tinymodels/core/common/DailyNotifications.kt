package com.ai.tinymodels.core.common

import com.ai.tinymodels.domain.daily.DailyGame
import android.graphics.Bitmap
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

    /** [tag] tells notifications of one channel apart. */
    fun dismiss(context: Context, tag: String = id) = NotificationManagerCompat.from(context).cancel(tag, NOTIFICATION_ID)

    @SuppressLint("MissingPermission") // Checked when posting, with a guard for concurrent revocation.
    fun post(
        context: Context, open: Intent, tag: String = id, picture: Bitmap? = null, action: Int? = null,
        build: NotificationCompat.Builder.(Context) -> Unit
    ): Boolean {
        if (!canPost(context)) return false
        val pending = PendingIntent.getActivity(
            context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, id)
            .setSmallIcon(R.drawable.ic_stat_tinymodels)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setColor(ACCENT)
            .apply {
                val text = localized(context)
                build(text)
                if (action != null) addAction(0, text.getString(action), pending)
                if (picture != null) {
                    // Small while folded, wide once opened.
                    setLargeIcon(picture)
                    setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as Bitmap?))
                }
            }
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(tag, NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    companion object {
        private const val NOTIFICATION_ID = 1
        private const val ACCENT = 0xFF6750A4.toInt()

        fun missingPermission(context: Context): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED

        private fun localized(context: Context): Context =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) context
            else AppLocale.wrapContext(context, AppLocaleStore.currentTag(context))
    }
}

/** One reminder for each daily game that has not been played yet. */
internal object DailyGameNotifier {
    val channel = DailyChannel("daily_challenge", R.string.daily_reminder_setting)

    /** [moves] is what the puzzle asks for; the word has none. */
    fun post(context: Context, game: DailyGame, moves: Int, streak: Int, picture: Bitmap?, open: Intent): Boolean =
        channel.post(context, open, tag = game.key, picture = picture, action = R.string.games_play) { text ->
            setContentTitle(text.getString(when (game) {
                DailyGame.CONNECT_FOUR -> R.string.daily_notification_title
                DailyGame.CHESS -> R.string.daily_notification_chess
                DailyGame.WORD -> R.string.daily_notification_word
            }))
            setContentText(when (game) {
                DailyGame.CONNECT_FOUR -> text.resources.getQuantityString(R.plurals.daily_notification_body, moves, moves)
                DailyGame.CHESS -> text.resources.getQuantityString(R.plurals.daily_chess_goal, moves, moves)
                DailyGame.WORD -> text.getString(R.string.daily_word_body)
            })
            if (streak >= 2) setSubText("🔥 " + text.resources.getQuantityString(R.plurals.games_streak_days, streak, streak))
        }

    fun dismiss(context: Context) = DailyGame.entries.forEach { channel.dismiss(context, it.key) }
}
