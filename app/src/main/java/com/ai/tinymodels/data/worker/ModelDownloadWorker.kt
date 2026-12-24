package com.ai.tinymodels.data.worker

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.ai.tinymodels.R
import com.ai.tinymodels.core.imagegen.DiffusionGgufProbe
import com.ai.tinymodels.core.network.dto.ModelDtoParser
import com.ai.tinymodels.core.network.HttpException
import com.ai.tinymodels.domain.model.ModelKindPolicy
import com.ai.tinymodels.domain.model.isVisionProjectorFile
import com.ai.tinymodels.core.common.DownloadNotifier
import com.ai.tinymodels.core.database.DownloadedModelDao
import com.ai.tinymodels.core.database.ModelFileDao
import com.ai.tinymodels.core.database.entities.DownloadedModelEntity
import com.ai.tinymodels.core.database.entities.ModelFileEntity
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.core.network.HuggingFaceApi
import com.ai.tinymodels.core.network.HuggingFaceAuth
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.usecase.model.ModelStorageGate
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.domain.usecase.model.ContentRangeParser
import com.ai.tinymodels.domain.usecase.model.DownloadPaths
import com.ai.tinymodels.domain.usecase.model.DownloadResumePolicy
import com.ai.tinymodels.domain.usecase.model.DownloadSpeed
import com.ai.tinymodels.domain.usecase.model.ResumeAction
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlin.coroutines.coroutineContext

/**
 * Downloads a model's LiteRT files in the foreground with a throttled progress
 * notification, then records the result in Room. Hilt-injected (DAO + API + OkHttp).
 *
 * Progress is posted to the system notification at most every [NOTIFY_INTERVAL_MS]
 * (or when the percent changes by >= 1) so the system isn't flooded with per-chunk
 * updates; the WorkManager `setProgress` flow to the UI still updates every chunk.
 * Terminal states post a complete / failed notification; a user cancel dismisses
 * the progress notification without a terminal post.
 */
@HiltWorker
class ModelDownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val downloadedModelDao: DownloadedModelDao,
    private val modelFileDao: ModelFileDao,
    private val api: HuggingFaceApi,
    private val auth: HuggingFaceAuth,
    private val client: OkHttpClient,
    private val modelManager: ModelManager,
) : CoroutineWorker(appContext, workerParams) {

    // Throttling state for notification updates.
    private var lastNotifyMs = 0L
    private var lastNotifiedPct = -1

    override suspend fun doWork(): Result {
        val modelId = inputData.getString(KEY_MODEL_ID) ?: return Result.failure()
        val directory = DownloadPaths.modelDirectory(applicationContext.filesDir, modelId)
        return ModelStorageGate.transfer(directory) { download(modelId, directory) }
    }

    private suspend fun download(modelId: String, modelDirectory: File): Result {
        val files = inputData.getStringArray(KEY_FILES)?.toList().orEmpty()
        var total = inputData.getLong(KEY_TOTAL_BYTES, 0L)
        val title = inputData.getString(KEY_MODEL_NAME)
            ?: applicationContext.getString(R.string.notification_downloading_title)
        var downloaded = 0L
        // The notification can carry a destructive Cancel action per file, so
        // a per-file job hands over its single file; a whole-model job cannot
        // (its Cancel must discard everything, handled by passing null).
        val singleFile = if (files.size == 1) files[0] else null

        // Jobs can come from Resume or an older UI. Re-read authoritative metadata rather
        // than trusting whichever hints happened to be stamped into an old work request.
        val details = try {
            withContext(Dispatchers.IO) {
                ModelDtoParser.parseDetails(api.getModelDetails(modelId, ROUTING_FIELDS))
            }
        } catch (error: java.io.IOException) {
            if (error is HttpException && error.code in setOf(401, 403, 404)) {
                val message = applicationContext.getString(
                    if (error.code == 404) R.string.model_kind_chat_download_unavailable else R.string.download_error_gated
                )
                markUnfinished(modelId, files, FileDownloadStatus.FAILED, message)
                return Result.failure(workDataOf(KEY_ERROR to message))
            }
            return Result.retry()
        } catch (_: org.json.JSONException) {
            val message = applicationContext.getString(R.string.model_kind_chat_download_unavailable)
            markUnfinished(modelId, files, FileDownloadStatus.FAILED, message)
            return Result.failure(workDataOf(KEY_ERROR to message))
        }
        val revision = details.sha?.takeIf { HASHED_REVISION.matches(it) }
        if (!details.id.equals(modelId, ignoreCase = true) || revision == null || files.isEmpty() ||
            files.any { !ModelKindPolicy.mayDownloadForChat(details, it) }
        ) {
            val message = applicationContext.getString(R.string.model_kind_chat_download_unavailable)
            markUnfinished(modelId, files, FileDownloadStatus.FAILED, message)
            return Result.failure(workDataOf(KEY_ERROR to message))
        }

        DownloadNotifier.createChannel(applicationContext)
        setForeground(createForegroundInfo(0L, total, title, modelId, singleFile))

        val startTimeMs = System.currentTimeMillis()
        // Bytes actually written by this job — resumed bytes are excluded so the
        // speed readout describes the transfer happening now.
        var transferredBytes = 0L
        var lastProgressEmitMs = 0L
        return try {
            files.forEach { fileName ->
                coroutineContext.ensureActive()
                val previousDownloaded = downloaded
                val url = api.fileUrl(modelId, fileName, revision)
                val target = DownloadPaths.finalFile(applicationContext.filesDir, modelId, fileName)
                val part = DownloadPaths.partFile(applicationContext.filesDir, modelId, fileName)
                // A per-file job knows its exact size; a whole-model job only
                // knows the sum, so it passes 0 and still resumes safely.
                val fileTotal = if (files.size == 1) total else 0L
                downloadFile(modelId, url, target, part, fileTotal) { fileDownloaded, delta, knownTotal ->
                    if (knownTotal > 0L) total = knownTotal
                    downloaded = previousDownloaded + fileDownloaded
                    transferredBytes += delta
                    val effectiveTotal = if (files.size == 1) total else fileTotal
                    val fileComplete = files.size == 1 && effectiveTotal > 0 && fileDownloaded >= effectiveTotal
                    val nowMs = System.currentTimeMillis()
                    // WorkManager's progress DB write is not free; emit at
                    // most every [DownloadProgressThrottle.INTERVAL_MS] (or the
                    // final chunk), never once per network read.
                    if (fileComplete || DownloadProgressThrottle.allowsEmit(lastProgressEmitMs, nowMs)) {
                        lastProgressEmitMs = nowMs
                        val progress = if (total > 0) downloaded.toFloat() / total else 0f
                        val speed = DownloadSpeed.bytesPerSecond(
                            transferredBytes = transferredBytes,
                            elapsedMs = nowMs - startTimeMs
                        )
                        setProgress(
                            workDataOf(
                                KEY_DOWNLOADED_BYTES to downloaded,
                                KEY_TOTAL_BYTES to total,
                                KEY_PROGRESS to progress,
                                KEY_BYTES_PER_SEC to speed
                            )
                        )
                        maybeNotifyProgress(title, downloaded, total, speed, modelId, singleFile)
                    }
                }
            }

            // ── All files finished successfully ──────────────────────────────────────
            // Only NOW insert the parent row into downloaded_models. This ensures
            // the model never appears in the "Downloaded" section unless every file
            // completed without cancellation or error.
            downloadedModelDao.insertIfAbsent(
                DownloadedModelEntity(
                    modelId = modelId,
                    author = inputData.getString(KEY_AUTHOR),
                    libraryName = inputData.getString(KEY_LIBRARY),
                    pipelineTag = inputData.getString(KEY_PIPELINE),
                    localPath = modelDirectory.absolutePath,
                    downloadedAt = System.currentTimeMillis()
                )
            )
            files.forEach { fileName ->
                val target = DownloadPaths.finalFile(applicationContext.filesDir, modelId, fileName)
                modelFileDao.insert(
                    ModelFileEntity(
                        modelId = modelId,
                        fileName = fileName,
                        status = FileDownloadStatus.DOWNLOADED.name,
                        sizeBytes = target.length(),
                        localPath = modelDirectory.absolutePath,
                        error = null,
                        format = ModelFormat.fromFileName(fileName)
                    )
                )
            }
            DownloadNotifier.notifyComplete(applicationContext, id, title)
            Result.success()
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            // Paused (or stopped by the system): KEEP the .part files so Resume
            // continues where it left off. Files that already finished stay
            // DOWNLOADED — only the ones still in flight become PAUSED.
            // Room's suspend DAO would throw immediately in this cancelled
            // coroutine, so the bookkeeping must run un-cancellable.
            withContext(NonCancellable) {
                markUnfinished(
                    modelId, files, FileDownloadStatus.PAUSED, null,
                    knownSizeBytes = if (files.size == 1) total else null
                )
                DownloadNotifier.cancelProgress(applicationContext, id)
            }
            throw cancellation
        } catch (exception: Exception) {
            // Unexpected error — mark unfinished files FAILED but keep their
            // partial bytes, so a retry can still resume them.
            markUnfinished(
                modelId, files, FileDownloadStatus.FAILED, exception.message,
                knownSizeBytes = if (files.size == 1) total else null
            )
            DownloadNotifier.notifyFailed(applicationContext, id, title, exception.message)
            val message = exception.message
                ?: applicationContext.getString(R.string.notification_download_failed)
            // 401/403 (gated repo, missing/invalid token or unaccepted license)
            // will never succeed on retry — fail fast with the reason.
            val authError = message.contains("HTTP 401") || message.contains("HTTP 403")
            if (authError || exception is ModelReplacementBlocked || exception is NotAChatCheckpoint) {
                Result.failure(workDataOf(KEY_ERROR to message))
            } else {
                Result.retry()
            }
        }
    }

    /** Posts a progress notification, throttled to avoid flooding the system. */
    private fun maybeNotifyProgress(
        title: String,
        downloaded: Long,
        total: Long,
        bytesPerSecond: Long,
        modelId: String,
        singleFile: String?
    ) {
        val nowMs = System.currentTimeMillis()
        val pct = if (total > 0) (downloaded * 100 / total).toInt() else 0
        val due = nowMs - lastNotifyMs >= NOTIFY_INTERVAL_MS
        val pctAdvanced = pct != lastNotifiedPct && (pct - lastNotifiedPct >= 1 || pct >= 100)
        if (!due && !pctAdvanced) return
        lastNotifyMs = nowMs
        lastNotifiedPct = pct
        DownloadNotifier.notifyProgress(
            applicationContext, id, title, downloaded, total, bytesPerSecond, modelId, singleFile
        )
    }

    private class ModelReplacementBlocked(message: String) : java.io.IOException(message)
    private class NotAChatCheckpoint(message: String) : java.io.IOException(message)

    /**
     * Downloads [url] into [target], resuming a previous `.part` file when the
     * server allows it. The final file only appears once every byte arrived, so
     * a half-written model can never be mistaken for a complete one.
     *
     * [onProgress] receives (absolute bytes for this file, bytes written by this
     * chunk) — the second value feeds the speed readout so resumed bytes are
     * never counted as transfer.
     */
    private suspend fun downloadFile(
        modelId: String,
        url: String,
        target: File,
        part: File,
        totalBytes: Long,
        onProgress: suspend (downloaded: Long, delta: Long, knownTotal: Long) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (target.exists() && modelManager.isAppServerReserved) {
            throw ModelReplacementBlocked(applicationContext.getString(R.string.model_mutation_stop_server))
        }
        part.parentFile?.mkdirs()
        var offset = DownloadResumePolicy.resumeOffset(part.length(), totalBytes)
        var expectedTotal = totalBytes
        var askedAgainWithoutRange = false

        while (true) {
            val request = auth.authorize(
                Request.Builder()
                    .url(url)
                    .get()
                    .apply {
                        DownloadResumePolicy.rangeHeader(offset)?.let { header("Range", it) }
                    }
            ).build()
            val call = client.newCall(request)
            // Abort a stalled socket read the moment this work is cancelled
            // (notification Cancel, in-app Pause, or preemption). Without this,
            // coroutine cancellation cannot preempt the blocking read and the
            // download lingers up to the 60s socket timeout.
            coroutineContext.job.invokeOnCompletion { cause ->
                if (cause is kotlinx.coroutines.CancellationException) call.cancel()
            }

            var repeatWithoutRange = false
            try {
                call.execute().use { response ->
                    when (val action = DownloadResumePolicy.actionFor(offset, response.code)) {
                        ResumeAction.FAIL -> {
                            if (response.code == 401) {
                                throw java.io.IOException(
                                    applicationContext.getString(R.string.download_error_gated)
                                )
                            }
                            throw java.io.IOException("HTTP ${response.code}")
                        }

                        ResumeAction.RESTART_WITHOUT_RANGE -> {
                            // 416: the body is an error page. Never write it.
                            if (askedAgainWithoutRange) {
                                throw java.io.IOException("HTTP ${response.code}")
                            }
                            askedAgainWithoutRange = true
                            repeatWithoutRange = true
                        }

                        ResumeAction.RESTART -> {
                            expectedTotal = expectedSize(totalBytes, response)
                            part.delete()
                            offset = 0L
                            writeBody(part, response, append = false, startAt = 0L, knownTotal = expectedTotal, onProgress = onProgress)
                        }

                        ResumeAction.APPEND -> {
                            val range = ContentRangeParser.parse(response.header("Content-Range"))
                            if (range != null && range.start != offset) {
                                // The server continued from somewhere else. Appending
                                // would splice unrelated bytes into the file.
                                if (askedAgainWithoutRange) {
                                    throw java.io.IOException(
                                        "Server resumed at ${range.start}, expected $offset"
                                    )
                                }
                                askedAgainWithoutRange = true
                                repeatWithoutRange = true
                            } else {
                                expectedTotal = expectedSize(totalBytes, response)
                                writeBody(part, response, append = true, startAt = offset, knownTotal = expectedTotal, onProgress = onProgress)
                            }
                        }
                    }
                }
            } catch (e: java.io.IOException) {
                // A cancelled call surfaces as SocketException("Socket closed"),
                // NOT CancellationException — convert it so doWork() takes the
                // cancel path (keep partial, mark PAUSED) instead of FAILED+retry.
                coroutineContext.ensureActive()
                throw e
            }

            if (repeatWithoutRange) {
                part.delete()
                offset = 0L
                continue
            }
            break
        }

        // A short file must never be promoted: it would be recorded as
        // DOWNLOADED and only explode when the model is loaded.
        if (expectedTotal > 0L && part.length() != expectedTotal) {
            throw java.io.IOException(
                "Incomplete download: ${part.length()} of $expectedTotal bytes"
            )
        }

        // The mutable Hub metadata is not a substitute for checking the actual bytes.
        // Keep an existing resident chat file intact when a mislabelled image is found.
        if (target.name.endsWith(".gguf", ignoreCase = true)) {
            val transfer = currentCoroutineContext()
            if (!DiffusionGgufProbe.hasExpectedDownloadRole(part, target.name.isVisionProjectorFile()) {
                    transfer.ensureActive()
                }) {
                if (part.exists() && !part.delete()) {
                    android.util.Log.w("ModelDownloadWorker", "Could not remove rejected staged chat checkpoint")
                }
                throw NotAChatCheckpoint(applicationContext.getString(R.string.model_kind_chat_download_unavailable))
            }
        }

        // Brand-new models can be added to the catalog while sharing. Replacement
        // is different: serialize publication and never unlink resident weights first.
        ModelStorageGate.publish {
            if (!target.exists()) {
                java.nio.file.Files.move(part.toPath(), target.toPath())
            } else if (!modelManager.withStorageAccess(modelId) {
                java.nio.file.Files.move(
                    part.toPath(), target.toPath(),
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                )
            }) {
                val reason = if (modelManager.isAppServerReserved) R.string.model_mutation_stop_server
                    else R.string.storage_model_busy
                throw ModelReplacementBlocked(applicationContext.getString(reason))
            }
        }
    }

    /** Body size from the response, preferring the size we were told up front. */
    private fun expectedSize(totalBytes: Long, response: Response): Long = when {
        totalBytes > 0L -> totalBytes
        else -> ContentRangeParser.parse(response.header("Content-Range"))?.total
            ?: response.body?.contentLength()
            ?: 0L
    }

    private suspend fun writeBody(
        part: File,
        response: Response,
        append: Boolean,
        startAt: Long,
        knownTotal: Long,
        onProgress: suspend (downloaded: Long, delta: Long, knownTotal: Long) -> Unit
    ) {
        val body = response.body ?: throw java.io.IOException("Empty body")
        part.parentFile?.mkdirs()
        // Report the resumed bytes immediately, otherwise a resumed job looks
        // stuck at 0% until the first chunk lands.
        if (startAt > 0L) onProgress(startAt, 0L, knownTotal)
        body.byteStream().use { input ->
            FileOutputStream(part, append).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var downloadedBytes = startAt
                var count: Int
                while (input.read(buffer).also { count = it } != -1) {
                    // Cooperative cancel: aborts promptly even when the socket
                    // close hasn't propagated yet.
                    currentCoroutineContext().ensureActive()
                    output.write(buffer, 0, count)
                    downloadedBytes += count
                    onProgress(downloadedBytes, count.toLong(), knownTotal)
                }
            }
        }
    }

    /** Marks every file that is not already fully downloaded with [status]. */
    private suspend fun markUnfinished(
        modelId: String,
        files: List<String>,
        status: FileDownloadStatus,
        error: String?,
        knownSizeBytes: Long? = null
    ) {
        val existing = modelFileDao.getByModelId(modelId)
        files.forEach { fileName ->
            val alreadyDownloaded = existing.firstOrNull { it.fileName == fileName }
                ?.status == FileDownloadStatus.DOWNLOADED.name
            if (!alreadyDownloaded) {
                modelFileDao.updateStatus(
                    modelId, fileName, status.name, knownSizeBytes, null, error
                )
            }
        }
    }

    private fun createForegroundInfo(
        downloaded: Long,
        total: Long,
        title: String,
        modelId: String,
        singleFile: String?
    ): ForegroundInfo {
        val notification = DownloadNotifier.progressNotification(
            applicationContext, id, title, downloaded, total, 0L, modelId, singleFile
        )
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                DownloadNotifier.notificationIdFor(id), notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(DownloadNotifier.notificationIdFor(id), notification)
        }
    }

    companion object {
        const val TAG = "model_download"
        private val HASHED_REVISION = Regex("[a-fA-F0-9]{40}")
        private val ROUTING_FIELDS = listOf("sha", "tags", "pipeline_tag", "library_name", "siblings", "gguf")
        const val KEY_MODEL_ID = "model_id"
        const val KEY_MODEL_NAME = "model_name"
        const val KEY_FILES = "files"
        const val KEY_AUTHOR = "author"
        const val KEY_LIBRARY = "library"
        const val KEY_PIPELINE = "pipeline"
        const val KEY_TOTAL_BYTES = "total_bytes"
        const val KEY_DOWNLOADED_BYTES = "downloaded_bytes"
        const val KEY_PROGRESS = "progress"
        const val KEY_BYTES_PER_SEC = "bytes_per_sec"
        const val KEY_ERROR = "error"

    
        private const val NOTIFY_INTERVAL_MS = 400L
    }

}

/** Limits progress emissions to avoid hammering the WorkManager database. */
internal object DownloadProgressThrottle {
    const val INTERVAL_MS = 200L

    fun allowsEmit(lastEmitMs: Long, nowMs: Long): Boolean =
        nowMs - lastEmitMs >= INTERVAL_MS
}
