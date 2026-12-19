package com.ai.tinymodels.data.imagegen

import android.app.ActivityManager
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import androidx.work.workDataOf
import com.ai.tinymodels.core.common.TinyConstants
import com.ai.tinymodels.core.database.ImageModelDao
import com.ai.tinymodels.core.database.entities.ImageModelEntity
import com.ai.tinymodels.core.imagegen.ImageModel
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.requiredFreeBytes
import com.ai.tinymodels.core.imagegen.verifyFiles
import com.ai.tinymodels.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
class ImageModelRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val dao: ImageModelDao,
    private val settings: SettingsRepository,
) {
    private val store = ImageModelPackageStore(File(context.filesDir, "image-models")) {
        context.filesDir.usableSpace
    }
    private val scheduling = Mutex()
    private val downloadMutations = Mutex()
    private val statusRefresh = MutableStateFlow(0L)
    private val preferences by lazy { context.getSharedPreferences("image_model_download_state", Context.MODE_PRIVATE) }
    private val manager get() = WorkManager.getInstance(context)
    private val transport by lazy { ImageModelDownloadTransport() }

    fun observeModels(): Flow<List<ImageModel>> = dao.observeAll().map { rows ->
        rows.mapNotNull { row ->
            val manifest = ImageModelCatalog.find(row.id) ?: return@mapNotNull null
            ImageModel(manifest, row.addedAtMillis, row.isImported).takeIf { store.filesReady(manifest) }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun importFrom(uri: Uri, onProgress: (Long, Long) -> Unit = { _, _ -> }): ImageModel =
        importIfRecognized(uri, true, onProgress) ?: transferError(ImageModelTransferIssue.INVALID_FILE)

    /** Null means an ordinary model; a recognized but damaged image must never fall back to chat. */
    suspend fun importIfRecognized(
        uri: Uri,
        imageStudioEnabled: Boolean,
        onProgress: (Long, Long) -> Unit,
    ): ImageModel? = io {
        val resolver = context.contentResolver
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) transferError(ImageModelTransferIssue.INVALID_FILE)
        val (name, size) = resolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@io null
            val nameCol = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeCol = cursor.getColumnIndex(OpenableColumns.SIZE)
            val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
            val bytes = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else null
            name to bytes?.takeIf { it >= 0 }
        } ?: return@io null
        val manifest = ImageModelCatalog.forImport(name, size) ?: run {
            if (ImageModelCatalog.withImportName(name) != null) transferError(ImageModelTransferIssue.INVALID_FILE)
            return@io null
        }
        if (!imageStudioEnabled) transferError(ImageModelTransferIssue.UNAVAILABLE)
        store.exclusive {
            checkDeviceFit(manifest)
            val total = manifest.files.single().sizeBytes
            onProgress(0, total)
            var lastUpdate = Long.MIN_VALUE / 2
            // Do not retain URI permissions or paths. Only the verified private copy survives.
            val installed = store.importSingle(
                manifest,
                source = { resolver.openInputStream(uri) ?: transferError(ImageModelTransferIssue.IO) },
                onProgress = { bytes ->
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastUpdate >= 120L || bytes == total) {
                        lastUpdate = now
                        onProgress(bytes, total)
                    }
                },
            )
            recordInstall(manifest, installed, isImported = true)
        }
    }

    /**
     * The entire native operation, including engine.close(), must be inside this block.
     * Do not return the directory or use it after the lease ends.
     */
    suspend fun <T> withInstalledModel(id: String, block: suspend (ImageModelManifest, File) -> T): T =
        store.exclusive {
            val manifest = withContext(Dispatchers.IO) {
                requireManifest(id).also {
                    if (dao.get(id) == null || !store.filesReady(it)) {
                        transferError(ImageModelTransferIssue.UNAVAILABLE)
                    }
                }
            }
            block(manifest, store.directory(id))
        }

    /** Export only into a folder picked by the user; never overwrite an existing document. */
    suspend fun exportModel(id: String, destination: Uri): Uri = io {
        if (destination.scheme != ContentResolver.SCHEME_CONTENT || !DocumentsContract.isTreeUri(destination)) {
            transferError(ImageModelTransferIssue.IO)
        }
        store.exclusive {
            val manifest = requireManifest(id)
            if (dao.get(id) == null) transferError(ImageModelTransferIssue.UNAVAILABLE)
            val resolver = context.contentResolver
            val folder = DocumentsContract.buildDocumentUriUsingTree(
                destination, DocumentsContract.getTreeDocumentId(destination)
            )
            store.exportSingle(manifest) { modelFile, input ->
                val document = DocumentsContract.createDocument(
                    resolver, folder, TinyConstants.MIME_TYPE_OCTET_STREAM, modelFile.name
                ) ?: transferError(ImageModelTransferIssue.IO)
                try {
                    val output = resolver.openOutputStream(document, "w")
                        ?: transferError(ImageModelTransferIssue.IO)
                    output.use {
                        val buffer = ByteArray(128 * 1024)
                        var copied = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            if (count == 0 || count > modelFile.sizeBytes - copied) {
                                transferError(ImageModelTransferIssue.INVALID_FILE)
                            }
                            it.write(buffer, 0, count)
                            copied += count
                        }
                        if (copied != modelFile.sizeBytes) transferError(ImageModelTransferIssue.INVALID_FILE)
                        currentCoroutineContext().ensureActive()
                    }
                    document
                } catch (failure: Exception) {
                    // Only delete the leaf we just created, not the selected folder or another file.
                    withContext(NonCancellable) {
                        runCatching { DocumentsContract.deleteDocument(resolver, document) }
                            .exceptionOrNull()?.let(failure::addSuppressed)
                    }
                    throw failure
                }
            }
        }
    }

    suspend fun delete(id: String): Unit = io {
        scheduling.withLock {
            store.exclusive {
                val manifest = requireManifest(id)
                withContext(NonCancellable) {
                    if (ImageModelCatalog.downloadable(id) != null) {
                        stopWork(id)
                        suppressLatest(id)
                    }
                    store.delete(manifest)
                    dao.delete(id)
                    refreshStatus()
                }
            }
        }
    }

    suspend fun clearAll(): Unit = io {
        scheduling.withLock {
            store.exclusive {
                withContext(NonCancellable) {
                    ImageModelCatalog.entries.filter { ImageModelCatalog.downloadable(it.id) != null }.forEach {
                        stopWork(it.id)
                        suppressLatest(it.id)
                    }
                    store.deleteAll()
                    dao.clear()
                    refreshStatus()
                }
            }
        }
    }

    suspend fun bytesUsed(): Long = io { store.bytesUsed() }

    /** Schedules a reviewed download only after the user accepts that exact revision's terms. */
    suspend fun download(id: String, acceptedLicenseId: String): Unit = io {
        scheduling.withLock {
            store.exclusive {
                val manifest = requireAuthorizedDownload(id, acceptedLicenseId)
                if (dao.get(id) != null && store.filesReady(manifest)) return@exclusive
                checkDeviceFit(manifest)
                val network = if (settings.getSettings().wifiOnlyDownloads) NetworkType.UNMETERED else NetworkType.CONNECTED
                val request = OneTimeWorkRequestBuilder<ImageModelDownloadWorker>()
                    .addTag("$ENQUEUED_TAG${System.currentTimeMillis()}")
                    .setInputData(workDataOf(
                        ImageModelDownloadWorker.MODEL_ID to id,
                        ImageModelDownloadWorker.ACCEPTED_LICENSE to acceptedLicenseId,
                    ))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(network).setRequiresStorageNotLow(true).build())
                    .build()
                manager.enqueueUniqueWork(workName(id), ExistingWorkPolicy.KEEP, request).await()
                refreshStatus()
            }
        }
    }

    fun observeDownloadStatus(id: String): Flow<ImageModelDownloadStatus> {
        val manifest = ImageModelCatalog.downloadable(id)
            ?: return flowOf(presentImageDownload(null, 0L, 0L, 0L, false))
        val total = manifest.files.sumOf { it.sizeBytes }
        return combine(workInfos(id), dao.observeAll(), statusRefresh) { work, installed, _ ->
            val suppressedWork = preferences.getString(id, null)
            val selected = pickLatestWork(work)?.takeUnless { it.id.toString() == suppressedWork }
            presentImageDownload(
                work = selected?.toDownloadSnapshot(),
                partialBytes = store.partialDownloadBytes(manifest),
                totalBytes = total,
                storageMargin = manifest.requiredFreeBytes() - total,
                installed = installed.any { it.id == id } && store.filesReady(manifest),
            )
        }.flowOn(Dispatchers.IO).distinctUntilChanged()
    }

    /** Pause stops the WorkManager job but retains the prefix and its validated size budget. */
    suspend fun pauseDownload(id: String): Unit = io {
        scheduling.withLock {
            requireDownload(id)
            stopWork(id)
            // Wait for transport cancellation/file close before reporting a stable paused prefix.
            downloadMutations.withLock { refreshStatus() }
        }
    }

    /** Cancel discards only staged download files; an already installed model is not removed. */
    suspend fun cancelDownload(id: String): Unit = io {
        scheduling.withLock {
            val manifest = requireDownload(id)
            withContext(NonCancellable) {
                stopWork(id)
                downloadMutations.withLock {
                    store.discardDownload(manifest)
                    suppressLatest(id)
                    refreshStatus()
                }
            }
        }
    }

    internal suspend fun downloadVerified(
        id: String,
        acceptedLicenseId: String?,
        onProgress: (downloaded: Long, total: Long, verifying: Boolean) -> Unit,
    ): ImageModel = io {
        downloadMutations.withLock {
            store.exclusive {
                val manifest = requireAuthorizedDownload(id, acceptedLicenseId)
                val installed = dao.get(id)
                val directory = store.directory(id)
                val coroutine = currentCoroutineContext()
                if (installed != null && store.filesReady(manifest) &&
                    manifest.verifyFiles(directory) { coroutine.ensureActive() }.isSuccess
                ) {
                    return@exclusive ImageModel(manifest, installed.addedAtMillis, installed.isImported)
                }
                checkDeviceFit(manifest)
                val staging = store.downloadDirectory(manifest)
                val total = manifest.files.sumOf { it.sizeBytes }
                var completed = 0L
                onProgress(store.partialDownloadBytes(manifest), total, false)
                try {
                    for (file in manifest.files) {
                        coroutine.ensureActive()
                        val part = staging.resolve(file.name)
                        if (part.length() != file.sizeBytes) {
                            transport.download(checkNotNull(file.downloadUrl), part, file.sizeBytes) { bytes ->
                                onProgress(completed + bytes, total, false)
                            }
                        }
                        completed += file.sizeBytes
                        onProgress(completed, total, false)
                    }
                    onProgress(total, total, true)
                    if (manifest.verifyFiles(staging) { coroutine.ensureActive() }.isFailure) {
                        transferError(ImageModelTransferIssue.INVALID_FILE)
                    }
                    val promoted = store.promote(manifest, staging)
                    if (!promoted) store.discardDownload(manifest)
                    recordInstall(manifest, promoted, isImported = false)
                } catch (failure: ImageModelTransferException) {
                    if (failure.reason == ImageModelTransferIssue.INVALID_FILE) store.discardDownload(manifest)
                    throw failure
                } finally {
                    refreshStatus()
                }
            }
        }
    }

    private fun checkDeviceFit(manifest: ImageModelManifest) {
        val activity = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo()
        activity?.getMemoryInfo(memory)
        if (memory.totalMem / MIB < manifest.minRamMb) transferError(ImageModelTransferIssue.LOW_RAM)
        store.requireFreeBytes(manifest.requiredFreeBytes() - store.partialDownloadBytes(manifest))
    }

    private suspend fun stopWork(id: String) {
        manager.cancelUniqueWork(workName(id)).await()
    }

    private fun workInfos(id: String) = manager.getWorkInfosForUniqueWorkFlow(workName(id))

    private suspend fun suppressLatest(id: String) {
        val cancelledWork = pickLatestWork(workInfos(id).first())?.id?.toString()
        // Persist the discard marker so a failed previous job cannot reappear after relaunch.
        if (!preferences.edit().putString(id, cancelledWork).commit()) {
            transferError(ImageModelTransferIssue.IO)
        }
    }

    private fun refreshStatus() {
        statusRefresh.update { it + 1 }
    }

    private fun pickLatestWork(list: List<WorkInfo>): WorkInfo? =
        list.maxWithOrNull(compareBy<WorkInfo> { !it.state.isFinished }.thenBy { info ->
            info.tags.firstNotNullOfOrNull { tag ->
                tag.takeIf { it.startsWith(ENQUEUED_TAG) }?.removePrefix(ENQUEUED_TAG)?.toLongOrNull()
            } ?: 0L
        })

    private fun WorkInfo.toDownloadSnapshot() = DownloadWorkSnapshot(
        stage = when (state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadWorkStage.QUEUED
            WorkInfo.State.RUNNING -> DownloadWorkStage.RUNNING
            WorkInfo.State.CANCELLED -> DownloadWorkStage.CANCELLED
            WorkInfo.State.SUCCEEDED -> DownloadWorkStage.SUCCEEDED
            WorkInfo.State.FAILED -> DownloadWorkStage.FAILED
        },
        verifying = progress.getBoolean(ImageModelDownloadWorker.VERIFYING, false),
        bytesPerSecond = progress.getLong(ImageModelDownloadWorker.BYTES_PER_SECOND, 0L),
        issue = outputData.getString(ImageModelDownloadWorker.ERROR)?.let { code ->
            ImageModelTransferIssue.entries.firstOrNull { it.name == code }
        },
    )

    private suspend fun recordInstall(
        manifest: ImageModelManifest,
        promoted: Boolean,
        isImported: Boolean,
    ): ImageModel =
        withContext(NonCancellable) {
            try {
                val row = if (promoted) null else dao.get(manifest.id)
                // Reusing an installed record never relabels its origin. A recovered copy
                // without a row is only reconstructed after a full verified import/download.
                val saved = row ?: ImageModelEntity(manifest.id, System.currentTimeMillis(), isImported)
                    .also { dao.upsert(it) }
                ImageModel(manifest, saved.addedAtMillis, saved.isImported)
            } catch (failure: Exception) {
                if (promoted) {
                    runCatching { store.delete(manifest) }.exceptionOrNull()?.let(failure::addSuppressed)
                }
                throw failure
            }
        }

    private fun requireManifest(id: String) = ImageModelCatalog.find(id) ?: transferError(ImageModelTransferIssue.UNAVAILABLE)
    private fun requireDownload(id: String) = ImageModelCatalog.downloadable(id) ?: transferError(ImageModelTransferIssue.UNAVAILABLE)
    private fun requireAuthorizedDownload(id: String, acceptedLicenseId: String?): ImageModelManifest {
        requireDownload(id)
        return ImageModelCatalog.authorizedDownload(id, acceptedLicenseId)
            ?: transferError(ImageModelTransferIssue.LICENSE_REQUIRED)
    }

    private fun workName(id: String) = "image-model-download:$id"

    private companion object {
        const val ENQUEUED_TAG = "image-model-enqueued:"
        const val MIB = 1024L * 1024L
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ImageModelTransferException) {
            throw failure
        } catch (failure: Exception) {
            throw ImageModelTransferException(ImageModelTransferIssue.IO, failure)
        }
    }
}
