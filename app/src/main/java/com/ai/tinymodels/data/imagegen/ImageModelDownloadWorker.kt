package com.ai.tinymodels.data.imagegen

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.DownloadNotifier
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

@HiltWorker
class ImageModelDownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: ImageModelRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val modelId = inputData.getString(MODEL_ID) ?: return Result.failure()
        val licenseId = inputData.getString(ACCEPTED_LICENSE)
        val manifest = ImageModelCatalog.authorizedDownload(modelId, licenseId)
            ?: return Result.failure(workDataOf(ERROR to ImageModelTransferIssue.LICENSE_REQUIRED.name))
        return try {
            DownloadNotifier.createChannel(applicationContext)
            val notification = NotificationCompat.Builder(applicationContext, DownloadNotifier.CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(applicationContext.getString(R.string.notification_downloading_title))
                .setContentText(applicationContext.getString(manifest.displayNameRes))
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setProgress(100, 0, true)
                // Cancel the work, not the verified prefix. Re-enqueue through download() to resume.
                .addAction(
                    0, applicationContext.getString(R.string.common_cancel),
                    WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
                )
            fun foreground() = ForegroundInfo(
                DownloadNotifier.notificationIdFor(id), notification.build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
            setForeground(foreground())
            var lastReport = 0L
            val rate = ImageModelTransferRate()
            repository.downloadVerified(modelId, licenseId) { bytes, total, verifying ->
                val now = SystemClock.elapsedRealtime()
                if (!verifying) rate.observe(bytes, now)
                if (now - lastReport > 800L || verifying) {
                    lastReport = now
                    setProgressAsync(workDataOf(
                        DOWNLOADED_BYTES to bytes,
                        TOTAL_BYTES to total,
                        VERIFYING to verifying,
                        BYTES_PER_SECOND to if (verifying) 0L else rate.bytesPerSecond(now),
                    ))
                    notification.setProgress(100, (bytes * 100L / total).toInt().coerceIn(0, 100), verifying)
                    setForegroundAsync(foreground())
                }
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: ImageModelTransferException) {
            val retryable = error.reason == ImageModelTransferIssue.BUSY || error.reason == ImageModelTransferIssue.IO
            if (retryable && runAttemptCount < 3) Result.retry()
            else Result.failure(workDataOf(ERROR to error.reason.name))
        } catch (_: IllegalStateException) {
            Result.failure(workDataOf(ERROR to ImageModelTransferIssue.UNAVAILABLE.name))
        }
    }

    companion object {
        internal const val MODEL_ID = "model_id"
        internal const val ACCEPTED_LICENSE = "accepted_license"
        internal const val VERIFYING = "verifying"
        const val DOWNLOADED_BYTES = "downloaded_bytes"
        const val TOTAL_BYTES = "total_bytes"
        internal const val BYTES_PER_SECOND = "bytes_per_second"
        const val ERROR = "error"
    }
}
