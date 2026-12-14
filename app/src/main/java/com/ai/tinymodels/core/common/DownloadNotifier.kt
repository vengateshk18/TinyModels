package com.ai.tinymodels.core.common

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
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
import com.ai.tinymodels.core.ui.Formatters
import com.ai.tinymodels.domain.usecase.model.DownloadEta
import com.ai.tinymodels.feature.models.DiscardDownloadActivity
import com.ai.tinymodels.feature.startup.appEntryIntent
import java.util.UUID

/**
 * Single source of truth for model-download system notifications.
 *
 * Builds the foreground **progress** notification (with a Cancel action) shown
 * while a `ModelDownloadWorker` runs, plus the terminal **complete** / **failed**
 * notifications posted when it finishes. Reuses the app's existing low-importance
 * download channel and launcher-icon resources; byte sizes are formatted with the
 * shared [Formatters] helper, so no new theme/font tokens are introduced.
 *
 * All posting is guarded by the `POST_NOTIFICATIONS` runtime permission on API 33+,
 * so a denial degrades gracefully to "no notification" (today's behavior).
 */
object DownloadNotifier {

    /** Matches the channel already created by `ModelDownloadWorker`. */
    const val CHANNEL_ID = "model_downloads"

    /** Fallback id used by the worker's foreground-service requirement. */
    const val NOTIFICATION_ID = 1001

    /** Extra carrying the WorkManager workId. */
    const val EXTRA_WORK_ID = "com.ai.tinymodels.extra.DOWNLOAD_WORK_ID"

    /** Extra carrying the model repo id, so a confirmation can discard per-file. */
    const val EXTRA_MODEL_ID = "com.ai.tinymodels.extra.MODEL_ID"

    /** Extra carrying the single file being downloaded (null for whole-model jobs). */
    const val EXTRA_FILE_NAME = "com.ai.tinymodels.extra.FILE_NAME"

    /** Action broadcast to `CancelDownloadReceiver` when the user taps Pause. */
    const val ACTION_PAUSE = "com.ai.tinymodels.action.PAUSE_DOWNLOAD"

    /** Creates the (low-importance, silent) download channel. Idempotent no-op if present. */
    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notification_channel_downloads),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
    }

    /** Stable notification id per work, so concurrent downloads don't clobber each other. */
    fun notificationIdFor(workId: UUID): Int = NOTIFICATION_ID + (workId.hashCode() and 0x0FFF)

    /** Distinct id for the terminal (complete/failed) notification of a given work. */
    private fun terminalIdFor(workId: UUID): Int = notificationIdFor(workId) + 0x1000

    /**
     * Determinate, ongoing progress notification with Pause + Cancel actions.
     *
     * Pause stops the job but keeps the partial file; Cancel asks first (a
     * dialog activity is launched), because tapping Cancel in the shade would
     * otherwise discard a long download with no chance to reconsider.
     */
    fun progressNotification(
        context: Context,
        workId: UUID,
        title: String,
        downloaded: Long,
        total: Long,
        bytesPerSecond: Long = 0L,
        modelId: String? = null,
        fileName: String? = null
    ): Notification {
        val percent = if (total > 0) (downloaded * 100 / total).toInt().coerceIn(0, 100) else 0
        val progressText = if (total > 0) {
            context.getString(
                R.string.notification_progress_bytes,
                Formatters.formatBytes(downloaded, context.resources),
                Formatters.formatBytes(total, context.resources),
                percent
            )
        } else {
            context.getString(
                R.string.notification_progress_downloading,
                Formatters.formatBytes(downloaded, context.resources)
            )
        }
        val eta = DownloadEta.label(downloaded, total, bytesPerSecond)
        val speedText = buildString {
            if (bytesPerSecond > 0) {
                append(
                    context.getString(
                        R.string.notification_speed,
                        Formatters.formatBytes(bytesPerSecond, context.resources)
                    )
                )
            }
            eta?.let {
                if (isNotEmpty()) append(" · ")
                append(it)
            }
        }
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(progressText)
            .setSubText(speedText.takeIf { it.isNotEmpty() })
            .setProgress(100, percent, total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent(context))
            .addAction(
                android.R.drawable.ic_media_pause,
                context.getString(R.string.notification_pause),
                pauseIntent(context, workId)
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                context.getString(R.string.notification_cancel),
                cancelIntent(context, workId, modelId, fileName)
            )
            .build()
    }

    /**
     * Post a progress update for [workId] (permission-guarded).
     *
     * Lint-safe: [canNotify] checks POST_NOTIFICATIONS up front and
     * [safeNotify] swallows a mid-flight [SecurityException]; the suppression
     * covers lint's inability to see the guard through the helper.
     */
    @SuppressLint("MissingPermission")
    fun notifyProgress(
        context: Context,
        workId: UUID,
        title: String,
        downloaded: Long,
        total: Long,
        bytesPerSecond: Long = 0L,
        modelId: String? = null,
        fileName: String? = null
    ) {
        if (!canNotify(context)) return
        safeNotify(context) {
            it.notify(
                notificationIdFor(workId),
                progressNotification(context, workId, title, downloaded, total, bytesPerSecond, modelId, fileName)
            )
        }
    }

    /** Post a "Download complete" notification and dismiss the progress one. */
    @SuppressLint("MissingPermission")
    fun notifyComplete(context: Context, workId: UUID, title: String) {
        if (!canNotify(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.notification_download_complete))
            .setContentText(title)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        safeNotify(context) {
            it.cancel(notificationIdFor(workId))
            it.notify(terminalIdFor(workId), notification)
        }
    }

    /** Post a "Download failed" notification and dismiss the progress one. */
    @SuppressLint("MissingPermission")
    fun notifyFailed(context: Context, workId: UUID, title: String, error: String?) {
        if (!canNotify(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.notification_download_failed))
            .setContentText(
                if (error.isNullOrBlank()) {
                    title
                } else {
                    context.getString(R.string.notification_failed_with_reason, title, error)
                }
            )
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        safeNotify(context) {
            it.cancel(notificationIdFor(workId))
            it.notify(terminalIdFor(workId), notification)
        }
    }

    /**
     * Runs [block] against [NotificationManagerCompat], swallowing a
     * [SecurityException] if the notification permission was revoked between
     * the [canNotify] check and the post (explicit handling, as lint requires
     * for `MissingPermission`).
     */
    private inline fun safeNotify(context: Context, block: (NotificationManagerCompat) -> Unit) {
        try {
            block(NotificationManagerCompat.from(context))
        } catch (_: SecurityException) {
            // Permission revoked mid-flight — downloads continue silently.
        }
    }

    /** Dismiss the progress notification for [workId] (used on cancel, no terminal post). */
    fun cancelProgress(context: Context, workId: UUID) {
        NotificationManagerCompat.from(context).cancel(notificationIdFor(workId))
    }

    /** True when we're allowed to post notifications (always true below API 33). */
    private fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** Tap-to-open intent that brings `MainActivity` to the front. */
    private fun openAppIntent(context: Context): PendingIntent {
        val launch = appEntryIntent(context)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context, 0, launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Broadcast intent for the Pause action, carrying the workId. */
    private fun pauseIntent(context: Context, workId: UUID): PendingIntent {
        val intent = Intent(ACTION_PAUSE)
            .setPackage(context.packageName)
            .putExtra(EXTRA_WORK_ID, workId.toString())
        return PendingIntent.getBroadcast(
            context, workId.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Cancel is destructive, so it does not act directly — it asks first by
     * launching a dialog activity that confirms before discarding anything.
     */
    private fun cancelIntent(
        context: Context,
        workId: UUID,
        modelId: String?,
        fileName: String?
    ): PendingIntent {
        val intent = Intent(context, DiscardDownloadActivity::class.java)
            .putExtra(EXTRA_WORK_ID, workId.toString())
            .apply {
                modelId?.let { putExtra(EXTRA_MODEL_ID, it) }
                fileName?.let { putExtra(EXTRA_FILE_NAME, it) }
            }
        return PendingIntent.getActivity(
            context, workId.hashCode() + 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
