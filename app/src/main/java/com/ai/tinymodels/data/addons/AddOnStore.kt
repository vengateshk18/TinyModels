package com.ai.tinymodels.data.addons

import android.content.Context
import android.net.ConnectivityManager
import android.content.pm.ServiceInfo
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.DownloadNotifier
import com.ai.tinymodels.data.imagegen.ImageModelDownloadTransport
import com.ai.tinymodels.domain.repository.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import com.ai.tinymodels.core.network.NetworkMonitor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class AddOnWait { CONNECTION, WIFI, QUEUED }

sealed interface AddOnState {
    data object Missing : AddOnState
    /** [progress] is null while waiting for a connection or for Wi-Fi. */
    data class Downloading(val progress: Float?, val bytes: Long = 0, val total: Long = 0, val waiting: AddOnWait? = null) : AddOnState
    data class Paused(val bytes: Long, val total: Long) : AddOnState
    data class Failed(val noSpace: Boolean) : AddOnState
    data object Ready : AddOnState
}

/** Optional downloads: their state, starting, stopping and removing them. */
@Singleton
class AddOnStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
    private val networkMonitor: NetworkMonitor
) {
    private val transport = ImageModelDownloadTransport()
    /** Bumped when files change without a download, so everybody looks again. */
    private val changes = MutableStateFlow(0)
    private val fileLocks = AddOn.entries.associateWith { Mutex() }
    private val downloadFlags = context.getSharedPreferences("addon_downloads", Context.MODE_PRIVATE)

    private fun installer(addOn: AddOn) = AddOnInstaller(File(context.filesDir, "$FOLDER/${addOn.key}"), transport::download)

    fun installed(addOn: AddOn): Boolean = installer(addOn).installed(addOn.files)
    fun file(addOn: AddOn, name: String): File = installer(addOn).file(name)
    fun bytesUsed(): Long = AddOn.entries.sumOf { installer(it).bytesUsed() }

    fun observe(addOn: AddOn): Flow<AddOnState> =
        combine(WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(workName(addOn)), changes, networkMonitor.isOnline) { works, _, online ->
            val work = works.firstOrNull { !it.state.isFinished } ?: works.lastOrNull()
            val bytes = installer(addOn).bytesUsed().coerceAtMost(addOn.bytes)
            val discarded = downloadFlags.getBoolean(addOn.key, false)
            when {
                installed(addOn) -> AddOnState.Ready
                work?.state == WorkInfo.State.RUNNING -> AddOnState.Downloading(work.progress.getFloat(PROGRESS, 0f), bytes, addOn.bytes)
                work?.state == WorkInfo.State.ENQUEUED || work?.state == WorkInfo.State.BLOCKED -> {
                    val connectivity = context.getSystemService(ConnectivityManager::class.java)
                    val reason = when {
                        !online -> AddOnWait.CONNECTION
                        work.constraints.requiredNetworkType == NetworkType.UNMETERED &&
                            connectivity?.isActiveNetworkMetered == true -> AddOnWait.WIFI
                        else -> AddOnWait.QUEUED
                    }
                    AddOnState.Downloading(null, bytes, addOn.bytes, reason)
                }
                !discarded && (work?.state == WorkInfo.State.CANCELLED || work == null && bytes > 0) ->
                    AddOnState.Paused(bytes, addOn.bytes)
                !discarded && work?.state == WorkInfo.State.FAILED -> AddOnState.Failed(work.outputData.getBoolean(NO_SPACE, false))
                else -> AddOnState.Missing
            }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun download(addOn: AddOn) {
        downloadFlags.edit().remove(addOn.key).apply()
        val network = if (settings.getSettings().wifiOnlyDownloads) NetworkType.UNMETERED else NetworkType.CONNECTED
        WorkManager.getInstance(context).enqueueUniqueWork(
            workName(addOn), ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<AddOnWorker>()
                .setInputData(workDataOf(KEY to addOn.key))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
                .build()
        )
    }

    /** Keeps what has arrived; [download] continues from there. */
    fun cancel(addOn: AddOn) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(addOn))
    }

    suspend fun discard(addOn: AddOn) = clearDownload(addOn, includeInstalled = false)

    suspend fun remove(addOn: AddOn) = clearDownload(addOn, includeInstalled = true)

    private suspend fun clearDownload(addOn: AddOn, includeInstalled: Boolean) = withContext(Dispatchers.IO) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(addOn)).result.get()
        fileLocks.getValue(addOn).withLock {
            if (includeInstalled || !installed(addOn)) installer(addOn).remove()
            downloadFlags.edit().putBoolean(addOn.key, true).apply()
            changes.update { it + 1 }
        }
    }

    internal suspend fun install(addOn: AddOn, progress: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
        fileLocks.getValue(addOn).withLock { installer(addOn).install(addOn.files, progress) }
        changes.update { it + 1 }
    }

    internal fun hasSpace(addOn: AddOn): Boolean =
        context.filesDir.usableSpace > addOn.bytes - installer(addOn).bytesUsed() + SPARE_BYTES

    companion object {
        const val FOLDER = "addons"
        internal const val KEY = "add_on"
        internal const val PROGRESS = "progress"
        internal const val NO_SPACE = "no_space"
        private const val SPARE_BYTES = 100L * 1024 * 1024
        private fun workName(addOn: AddOn) = "add_on_${addOn.key}"
    }
}

@HiltWorker
class AddOnWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val store: AddOnStore
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val addOn = AddOn.from(inputData.getString(AddOnStore.KEY)) ?: return Result.failure()
        if (!store.hasSpace(addOn)) return Result.failure(workDataOf(AddOnStore.NO_SPACE to true))
        DownloadNotifier.createChannel(applicationContext)
        val notification = NotificationCompat.Builder(applicationContext, DownloadNotifier.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_tinymodels)
            .setContentTitle(applicationContext.getString(R.string.notification_downloading_title))
            .setContentText(applicationContext.getString(addOn.title))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, 0, true)
            .addAction(0, applicationContext.getString(R.string.voice_addon_pause),
                WorkManager.getInstance(applicationContext).createCancelPendingIntent(id))
        fun foreground() = ForegroundInfo(
            DownloadNotifier.notificationIdFor(id), notification.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        return try {
            setForeground(foreground())
            var reported = 0L
            store.install(addOn) { done, total ->
                val now = SystemClock.elapsedRealtime()
                if (now - reported > REPORT_EVERY_MS) {
                    reported = now
                    setProgressAsync(workDataOf(AddOnStore.PROGRESS to done.toFloat() / total))
                    notification.setProgress(100, (done * 100 / total).toInt(), false)
                    setForegroundAsync(foreground())
                }
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: DamagedAddOn) {
            if (runAttemptCount < 1) Result.retry() else Result.failure()
        } catch (_: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private companion object {
        const val REPORT_EVERY_MS = 600L
    }
}
