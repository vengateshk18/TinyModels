package com.ai.tinymodels.feature.storage

import com.ai.tinymodels.data.documents.DocumentsDatabase
import com.ai.tinymodels.data.documents.DocumentLibrary
import com.ai.tinymodels.data.addons.AddOnStore
import com.ai.tinymodels.data.addons.AddOn
import android.content.Context
import com.ai.tinymodels.R
import com.ai.tinymodels.core.database.ChatDao
import com.ai.tinymodels.core.database.ModelFileDao
import com.ai.tinymodels.core.database.TinyModelsDatabase
import com.ai.tinymodels.core.database.entities.ModelFileEntity
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.data.daily.DailyChallengeStore
import com.ai.tinymodels.data.discover.DiscoverDigestHistory
import com.ai.tinymodels.data.discover.DiscoverRepository
import com.ai.tinymodels.data.games.GameSessionDao
import com.ai.tinymodels.data.games.GamesDatabase
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.data.imagegen.ImageModelTransferException
import com.ai.tinymodels.data.imagegen.ImageModelTransferIssue
import com.ai.tinymodels.data.repository.SettingsRepositoryImpl
import com.ai.tinymodels.domain.model.DiscoverFollows
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.usecase.model.ModelStorageGate
import com.ai.tinymodels.domain.usecase.model.DownloadModelUseCase
import com.ai.tinymodels.domain.usecase.model.DownloadPaths
import com.ai.tinymodels.feature.discover.ArticleReadingPositions
import com.ai.tinymodels.feature.discover.PaperPdfViewModel
import com.ai.tinymodels.feature.discover.PaperReadingPositions
import com.ai.tinymodels.feature.storage.StorageCalculator.deleteFile
import com.ai.tinymodels.feature.storage.StorageCalculator.filesUnder
import com.ai.tinymodels.feature.storage.StorageCalculator.sumBytes
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex

internal class StorageUnavailable(val reason: Int) : Exception()

/** IO only. Share the operation lock across screen instances and navigation. */
@Singleton
internal class StorageData @Inject constructor(
    @ApplicationContext private val context: Context,
    private val models: ModelFileDao,
    private val chats: ChatDao,
    val games: GameSessionDao,
    private val engine: ModelManager,
    private val downloads: DownloadModelUseCase,
    private val settings: SettingsRepositoryImpl,
    private val discover: DiscoverRepository,
    private val digest: DiscoverDigestHistory,
    private val challenge: DailyChallengeStore,
    private val articles: ArticleReadingPositions,
    private val papers: PaperReadingPositions,
    val images: GeneratedImageRepository,
    private val imageModels: ImageModelRepository,
    private val documents: DocumentLibrary,
    private val addOns: AddOnStore
) {
    val operations = Mutex()
    private val modelsRoot get() = File(context.filesDir, "models")
    private val photosRoot get() = File(context.filesDir, "chat_images")
    private val pdfRoot get() = File(context.cacheDir, "paper-pdfs")

    private fun ModelFileEntity.destination() = DownloadPaths.finalFile(context.filesDir, modelId, fileName)

    private suspend fun cleanModels(directory: File?, remove: suspend () -> Unit) {
        val allowed = ModelStorageGate.clean(directory) {
            val queued = downloads.observeActiveDownloads().first().any {
                directory == null || DownloadPaths.modelDirectory(context.filesDir, it.modelId) == directory
            }
            if (queued) throw StorageUnavailable(R.string.storage_download_active)
            remove()
        }
        if (!allowed) throw StorageUnavailable(R.string.storage_download_active)
    }

    private fun unavailableModelMutation() = StorageUnavailable(
        if (engine.isAppServerReserved) R.string.model_mutation_stop_server else R.string.storage_model_busy
    )

    suspend fun removeModelFile(modelId: String, fileName: String) =
        cleanModels(DownloadPaths.modelDirectory(context.filesDir, modelId)) {
            val row = checkNotNull(models.getByModelIdAndFile(modelId, fileName))
            val target = row.destination()
            check(row.status == FileDownloadStatus.DOWNLOADED.name && target.parent == row.localPath)
            val removed = engine.withStorageAccess(modelId) {
                deleteFile(modelsRoot, target)
                // Never recursively delete the parent: siblings can include resumable downloads.
                models.removeDownloadedFile(modelId, fileName)
            }
            if (!removed) throw unavailableModelMutation()
        }

    suspend fun removePartial(item: PartialDownloadStorageItem) {
        val file = File(item.path)
        check(file.name.endsWith(".part"))
        cleanModels(file.parentFile) {
            val tracked = models.getAll().find {
                DownloadPaths.partFile(context.filesDir, it.modelId, it.fileName) == file
            }
            deleteFile(modelsRoot, file)
            if (tracked != null && tracked.status != FileDownloadStatus.DOWNLOADED.name) {
                models.updateStatus(tracked.modelId, tracked.fileName, FileDownloadStatus.NOT_DOWNLOADED.name, null, null, null)
            }
        }
    }

    suspend fun removeOrphan(path: String) {
        val file = File(path)
        check(!file.name.endsWith(".part"))
        cleanModels(file.parentFile) {
            // An untracked checkpoint or projector can still be mapped by a closing runtime.
            val removed = engine.withStorageFileAccess(file) {
                check(models.getAll().none { it.status == FileDownloadStatus.DOWNLOADED.name && it.destination() == file })
                deleteFile(modelsRoot, file)
            }
            if (!removed) throw unavailableModelMutation()
        }
    }

    /** Forked conversations can reference the same immutable attachment. Never delete a live reference. */
    suspend fun removeChats(chatId: String? = null, imagesOnly: Boolean = false) {
        val paths = chatId?.let { chats.imagePaths(it).toSet() }
        val photos = filesUnder(photosRoot).filter { paths == null || it.absolutePath in paths }
        when {
            imagesOnly -> chats.detachImages()
            chatId != null -> chats.removeChatWithMessages(chatId)
            else -> chats.removeAllWithMessages()
        }
        if (!imagesOnly) images.cleanWallpapers()
        val remaining = chats.imagePaths(null).toSet()
        photos.filterNot { it.absolutePath in remaining }.forEach { deleteFile(photosRoot, it) }
    }

    suspend fun removeFollows() {
        // An empty list alone would still send the top stories. The application observer
        // cancels scheduled work, and the worker rechecks this preference before delivery.
        settings.setDiscoverDigestEnabled(false)
        settings.setDiscoverFollows(DiscoverFollows())
        digest.clearHistory()
    }

    suspend fun removeGames() {
        games.clearAll()
        challenge.clear()
    }

    suspend fun removeDocuments() = documents.deleteAll()

    suspend fun removeAddOns() = AddOn.entries.forEach { addOns.remove(it) }

    suspend fun removeDiscoverCache() = discover.clearCache { root ->
        filesUnder(root).forEach { deleteFile(root, it) }
    }

    fun removeReadingPositions() {
        articles.clearPositions()
        papers.clearPositions()
    }

    private fun savedPdfs() = filesUnder(pdfRoot).filter { it.extension == "pdf" }

    fun removePdfs() = PaperPdfViewModel.clearCachedPapers {
        savedPdfs().forEach { deleteFile(pdfRoot, it) }
    }

    fun removeTemporaryMedia() {
        StorageCalculator.expiredTemporaryFiles(context.cacheDir).forEach { deleteFile(context.cacheDir, it) }
    }

    suspend fun removeImageModels() {
        try {
            imageModels.clearAll()
        } catch (failure: ImageModelTransferException) {
            if (failure.reason == ImageModelTransferIssue.BUSY) throw StorageUnavailable(R.string.storage_model_busy)
            throw failure
        }
    }

    suspend fun reset() {
        cleanModels(null) {
            val cleared = engine.withStorageAccess(null) {
                // Reject a diffusion lease or download before mutating text models or user content.
                removeImageModels()
                filesUnder(modelsRoot).forEach { deleteFile(modelsRoot, it) }
                models.clearStorage()
            }
            if (!cleared) throw unavailableModelMutation()
        }
        images.deleteAll()
        images.clearBenchmarks()
        removeFollows()
        removeChats()
        removeGames()
        removeDocuments()
        removeAddOns()
        removeDiscoverCache()
        removePdfs()
        removeReadingPositions()
        removeTemporaryMedia()
        settings.resetPreferences()
    }

    suspend fun scan(): StorageBreakdown {
        val rows = models.getAll()
        val ready = rows.filter { it.status == FileDownloadStatus.DOWNLOADED.name }
            .associateBy { it.destination() }
        val pending = rows.filterNot { it.status == FileDownloadStatus.DOWNLOADED.name }
            .associateBy { DownloadPaths.partFile(context.filesDir, it.modelId, it.fileName) }
        val activeDirs = downloads.observeActiveDownloads().first()
            .mapTo(mutableSetOf()) { DownloadPaths.modelDirectory(context.filesDir, it.modelId) }
        val downloaded = mutableListOf<DownloadedModelStorageItem>()
        val partials = mutableListOf<PartialDownloadStorageItem>()
        val leftovers = mutableListOf<OrphanFileStorageItem>()
        for (file in filesUnder(modelsRoot)) {
            val row = ready[file]
            val directory = checkNotNull(file.parentFile)
            val active = directory in activeDirs
            val size = file.length()
            when {
                row != null -> downloaded += DownloadedModelStorageItem(
                    row.modelId, row.fileName, file.name, size, file.absolutePath
                )
                file.name.endsWith(".part") -> {
                    val partial = pending[file]
                    partials += PartialDownloadStorageItem(
                        partial?.modelId, partial?.fileName, file.name.removeSuffix(".part"),
                        partial?.modelId ?: directory.name, size, file.absolutePath, active
                    )
                }
                // Completed siblings of an in-flight multi-file download aren't orphans.
                !active -> leftovers += OrphanFileStorageItem(file.name, directory.name, size, file.absolutePath)
            }
        }
        val chatItems = chats.storageChats().map {
            ChatStorageItem(it.chatId, it.title.ifBlank { context.getString(R.string.storage_untitled_chat) }, it.messageCount)
        }
        val photos = filesUnder(photosRoot)
        val pdfs = savedPdfs()
        val preferences = settings.getSettings()
        val gameCount = games.count()
        val database = context.getDatabasePath(TinyModelsDatabase.NAME)
        val gameDatabase = context.getDatabasePath(GamesDatabase.NAME)
        val documentDatabase = context.getDatabasePath(DocumentsDatabase.NAME)
        val generated = images.usage()
        return StorageBreakdown(
            generatedImageBytes = generated.bytes,
            generatedImageCount = generated.count,
            wallpaperBytes = generated.wallpaperBytes,
            imageModelBytes = imageModels.bytesUsed(),
            downloadedModelsBytes = downloaded.sumOf { it.sizeBytes },
            downloadedModelItems = downloaded.sortedByDescending { it.sizeBytes },
            partialDownloadBytes = partials.sumOf { it.sizeBytes },
            partialDownloadItems = partials.sortedByDescending { it.sizeBytes },
            orphanFileBytes = leftovers.sumOf { it.sizeBytes },
            orphanFileItems = leftovers.sortedByDescending { it.sizeBytes },
            databaseBytes = database.length(),
            databaseWalBytes = sidecarBytes(database),
            chatImageBytes = sumBytes(photos),
            chatImageCount = photos.size,
            chatItems = chatItems,
            messageCount = chatItems.sumOf { it.messageCount },
            totalTokensGenerated = chats.totalTokensGenerated(),
            pausedDownloadCount = pending.values.count { it.status == FileDownloadStatus.PAUSED.name },
            gamesBytes = gameDatabase.length() + sidecarBytes(gameDatabase),
            gameCount = gameCount,
            documentBytes = documentDatabase.length() + sidecarBytes(documentDatabase),
            documentCount = documents.count(),
            addOnBytes = addOns.bytesUsed(),
            discoverCacheBytes = StorageCalculator.directorySize(File(context.cacheDir, "discover")),
            discoverFollowCount = preferences.discoverFollows.run { authors.size + tagsAndTopics.size },
            discoverDigestEnabled = preferences.discoverDigestEnabled,
            readingPositionCount = papers.count() + articles.count(),
            paperPdfBytes = sumBytes(pdfs),
            paperPdfCount = pdfs.size,
            appCacheBytes = sumBytes(StorageCalculator.expiredTemporaryFiles(context.cacheDir))
        )
    }

    private fun sidecarBytes(db: File) = File(db.path + "-wal").length() + File(db.path + "-shm").length()
}
