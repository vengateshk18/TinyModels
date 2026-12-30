package com.ai.tinymodels.feature.models

import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelDetails
import com.ai.tinymodels.domain.model.CatalogPage
import com.ai.tinymodels.domain.model.ModelFilter
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.usecase.model.ActiveDownload
import com.ai.tinymodels.domain.usecase.model.DownloadModelUseCase
import com.ai.tinymodels.domain.usecase.model.DownloadStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.data.addons.AddOnState
import com.ai.tinymodels.data.imagegen.ImageModelDownloadPhase
import com.ai.tinymodels.data.imagegen.ImageModelDownloadStatus
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.feature.models.downloaded.Essential
import com.ai.tinymodels.feature.models.downloaded.EssentialModel
import com.ai.tinymodels.feature.models.downloaded.EssentialModels
import com.ai.tinymodels.feature.models.downloaded.LibrarySources
import com.ai.tinymodels.feature.models.downloaded.asTransfer
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.UUID

/**
 * Feature tests for [DownloadedModelsViewModel]: the on-disk availability
 * filter, storage totals and delete/active-model handling.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadedModelsViewModelTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val repo = FakeDownloadedModelsRepository()
    private val modelManager = mockk<ModelManager>(relaxed = true)
    private val downloadUseCase = mockk<DownloadModelUseCase>(relaxed = true)

    private val sources = mockk<LibrarySources> { every { library(any(), any()) } returns flowOf() }
    private val imageModels = mockk<ImageModelRepository>(relaxUnitFun = true)
    private val essentials = mockk<EssentialModels>(relaxUnitFun = true)

    private var viewModelUnderTest: DownloadedModelsViewModel? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { downloadUseCase.observeActiveDownloads() } returns flowOf(emptyList())
        every { modelManager.loadedModelId } returns null
    }

    @After
    fun tearDown() {
        try {
            runBlocking { viewModelUnderTest?.viewModelScope?.coroutineContext?.job?.cancelAndJoin() }
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun createViewModel() = DownloadedModelsViewModel(repo, modelManager, downloadUseCase, sources, imageModels, essentials)
        .also { viewModelUnderTest = it }

    private fun presentFile(name: String = "present.litertlm", size: Long = 100L) =
        DownloadedModelFile(
            modelId = "m",
            fileName = name,
            status = FileDownloadStatus.DOWNLOADED,
            sizeBytes = size,
            localPath = temp.root.absolutePath,
            error = null
        ).also { temp.newFile(name) }

    private suspend fun awaitFiles(
        viewModel: DownloadedModelsViewModel,
        expected: Int
    ): List<DownloadedModelFile> {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 5_000) {
            val current = viewModel.downloadedFiles.value
            if (current.size == expected) return current
            delay(50)
        }
        error("Timed out waiting for $expected files, got ${viewModel.downloadedFiles.value}")
    }

    @Test
    fun `every kind of download is paused, continued and dropped where it is kept`() = runBlocking {
        val viewModel = createViewModel()
        val manifest = ImageModelCatalog.entries.first()
        val picture = ImageModelDownloadStatus(ImageModelDownloadPhase.PAUSED, 1, 2, 0).asTransfer(manifest, "SDXS", "licence")!!
        val voices = EssentialModel(Essential.VOICES, AddOnState.Paused(1, 2)).asTransfer()!!
        viewModel.pause(picture); viewModel.resume(picture); viewModel.drop(picture)
        viewModel.pause(voices); viewModel.resume(voices); viewModel.drop(voices)
        coVerify(timeout = 2_000) {
            imageModels.pauseDownload(manifest.id); imageModels.download(manifest.id, "licence"); imageModels.cancelDownload(manifest.id)
            essentials.pause(Essential.VOICES); essentials.download(Essential.VOICES); essentials.discard(Essential.VOICES)
        }
    }

    @Test
    fun `a download that cannot continue is reported`() = runBlocking {
        coEvery { imageModels.download(any(), any()) } throws IllegalStateException()
        val viewModel = createViewModel()
        viewModel.resume(ImageModelDownloadStatus(ImageModelDownloadPhase.PAUSED, 1, 2, 0).asTransfer(ImageModelCatalog.entries.first(), "SDXS", "licence")!!)
        assertTrue(withTimeout(2_000) { viewModel.downloadProblem.first { it } })
    }

    @Test
    fun `files missing on disk are hidden`() = runBlocking {
        repo.downloadedFiles.value = listOf(
            presentFile(),
            DownloadedModelFile(
                modelId = "m",
                fileName = "gone.litertlm",
                status = FileDownloadStatus.DOWNLOADED,
                sizeBytes = 50L,
                localPath = temp.root.absolutePath,
                error = null
            )
        )
        val viewModel = createViewModel()

        val visible = awaitFiles(viewModel, expected = 1)
        assertEquals("present.litertlm", visible.single().fileName)
    }

    @Test
    fun `imported files are shown with flag preserved`() = runBlocking {
        val imported = presentFile("imported.litertlm").copy(isImported = true)
        repo.downloadedFiles.value = listOf(imported)
        val viewModel = createViewModel()

        val visible = awaitFiles(viewModel, expected = 1)
        assertTrue(visible.single().isImported)
    }

    @Test
    fun `total size sums only visible files`() = runBlocking {
        repo.downloadedFiles.value = listOf(
            presentFile("a.litertlm", size = 100L),
            presentFile("b.litertlm", size = 200L),
            DownloadedModelFile(
                modelId = "m",
                fileName = "gone.litertlm",
                status = FileDownloadStatus.DOWNLOADED,
                sizeBytes = 9_999L,
                localPath = temp.root.absolutePath,
                error = null
            )
        )
        val viewModel = createViewModel()

        awaitFiles(viewModel, expected = 2)
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 5_000) {
            if (viewModel.totalSizeBytes.value == 300L) break
            delay(50)
        }
        assertEquals(300L, viewModel.totalSizeBytes.value)
    }

    @Test
    fun `delete is allowed only inside the runtime grant`() = runBlocking {
        coEvery { modelManager.withStorageAccess("m", any()) } coAnswers {
            secondArg<suspend () -> Unit>().invoke()
            true
        }
        val viewModel = createViewModel()
        val model = DownloadedModel("m", null, null, null, temp.root.absolutePath, 0L)
        viewModel.delete(model)
        kotlinx.coroutines.withTimeout(5_000) {
            while (repo.deletedModels.isEmpty()) delay(10)
        }
        coVerify(exactly = 1) { modelManager.withStorageAccess("m", any()) }
        coVerify(exactly = 0) { modelManager.unloadModel() }
        assertTrue(repo.deletedModels.contains("m"))
    }

    @Test
    fun `server-owned model deletion reports the reason without touching files`() = runBlocking {
        every { modelManager.isAppServerReserved } returns true
        val viewModel = createViewModel()
        val model = DownloadedModel("m", null, null, null, temp.root.absolutePath, 0L)
        viewModel.delete(model)
        val reason = kotlinx.coroutines.withTimeout(5_000) { viewModel.removalError.first { it != null } }
        assertEquals(com.ai.tinymodels.R.string.model_mutation_stop_server, reason)
        coVerify(exactly = 0) { modelManager.withStorageAccess(any(), any()) }
        assertTrue(repo.deletedModels.isEmpty())
    }

    @Test
    fun `pausing a live download marks the file paused immediately and keeps its total size`() = runBlocking {
        repo.seedFile(fileName = "f.gguf", status = FileDownloadStatus.DOWNLOADING, sizeBytes = 0L)
        val viewModel = createViewModel()
        val workId = UUID.randomUUID()
        val row = ActiveDownload(
            workId = workId,
            modelId = "m",
            fileName = "f.gguf",
            status = DownloadStatus.DOWNLOADING,
            downloadedBytes = 20L,
            totalBytes = 100L
        )

        viewModel.pauseDownload(row)

        verify { downloadUseCase.pauseActive(workId) }
        awaitStatus("m", "f.gguf", FileDownloadStatus.PAUSED)
        assertEquals(100L, repo.modelFiles.value.first { it.fileName == "f.gguf" }.sizeBytes)
    }

    @Test
    fun `pausing never downgrades a file that already finished`() = runBlocking {
        repo.seedFile(fileName = "f.gguf", status = FileDownloadStatus.DOWNLOADED)
        val viewModel = createViewModel()
        val workId = UUID.randomUUID()

        viewModel.pauseDownload(
            ActiveDownload(
                workId = workId,
                modelId = "m",
                fileName = "f.gguf",
                status = DownloadStatus.DOWNLOADING
            )
        )

        verify { downloadUseCase.pauseActive(workId) }
        delay(200)
        assertEquals(FileDownloadStatus.DOWNLOADED, repo.statusOf("m", "f.gguf"))
        assertTrue(repo.statusUpdates.none { it.second == FileDownloadStatus.PAUSED })
    }

    @Test
    fun `resuming a stopped download re-enqueues it and flips the row to downloading`() = runBlocking {
        repo.seedFile(fileName = "f.gguf", status = FileDownloadStatus.PAUSED, sizeBytes = 500L)
        val viewModel = createViewModel()

        viewModel.resumeDownload(
            ActiveDownload(
                modelId = "m",
                fileName = "f.gguf",
                status = DownloadStatus.PAUSED,
                totalBytes = 500L
            )
        )

        // resumeDownload() launches on Dispatchers.IO; wait for the call instead
        // of racing it, which flakes under full-suite load.
        verify(timeout = 5_000) { downloadUseCase.resumeFile("m", "f.gguf", 500L) }
        awaitStatus("m", "f.gguf", FileDownloadStatus.DOWNLOADING)
    }

    @Test
    fun `cancelling a stopped download discards its partial bytes and resets the row`() = runBlocking {
        repo.seedFile(fileName = "f.gguf", status = FileDownloadStatus.PAUSED)
        val viewModel = createViewModel()

        viewModel.cancelDownload(
            ActiveDownload(modelId = "m", fileName = "f.gguf", status = DownloadStatus.PAUSED)
        )

        awaitStatus("m", "f.gguf", FileDownloadStatus.NOT_DOWNLOADED)
        coVerify { downloadUseCase.discardPartial("m", "f.gguf") }
    }

    /** Polls the fake repo until [fileName] reaches [expected] (Room lags the call). */
    private suspend fun awaitStatus(
        modelId: String,
        fileName: String,
        expected: FileDownloadStatus
    ) {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 5_000) {
            if (repo.statusOf(modelId, fileName) == expected) return
            delay(50)
        }
        error(
            "Timed out waiting for $expected, got ${repo.statusOf(modelId, fileName)} " +
                "(updates: ${repo.statusUpdates})"
        )
    }
}

/** In-memory ModelRepository fake for the downloaded-models screen. */
private class FakeDownloadedModelsRepository : ModelRepository {
    val downloadedFiles = MutableStateFlow<List<DownloadedModelFile>>(emptyList())
    val deletedModels = mutableListOf<String>()

    /** All model files this fake knows about — backs the file queries below. */
    val modelFiles = MutableStateFlow<List<DownloadedModelFile>>(emptyList())

    /** Files the screen should render in its "Paused" group. */
    val pausedFiles = MutableStateFlow<List<DownloadedModelFile>>(emptyList())

    /** Every status write, as "modelId/fileName" to the new status. */
    val statusUpdates = mutableListOf<Pair<String, FileDownloadStatus>>()

    /** Inserts (or replaces) a file row so tests can seed a known state. */
    fun seedFile(
        modelId: String = "m",
        fileName: String,
        status: FileDownloadStatus,
        sizeBytes: Long = 100L
    ) {
        modelFiles.value = modelFiles.value.filterNot {
            it.modelId == modelId && it.fileName == fileName
        } + DownloadedModelFile(
            modelId = modelId,
            fileName = fileName,
            status = status,
            sizeBytes = sizeBytes,
            localPath = "/tmp",
            error = null
        )
    }

    fun statusOf(modelId: String, fileName: String): FileDownloadStatus? =
        modelFiles.value.firstOrNull { it.modelId == modelId && it.fileName == fileName }?.status

    override fun observeDownloadedFiles(): Flow<List<DownloadedModelFile>> = downloadedFiles
    
    
    override suspend fun getBrowseCollections(): com.ai.tinymodels.core.common.AppResult<List<com.ai.tinymodels.domain.model.ModelCollection>> =
        com.ai.tinymodels.core.common.AppResult.Success(emptyList())

    override suspend fun getCollectionModels(
        slug: String
    ): com.ai.tinymodels.core.common.AppResult<com.ai.tinymodels.domain.model.ModelCollectionDetail> =
        com.ai.tinymodels.core.common.AppResult.Error(com.ai.tinymodels.core.common.AppError.Unknown("not stubbed"))

    override suspend fun getCollectionsPage(
        page: Int
    ): com.ai.tinymodels.core.common.AppResult<com.ai.tinymodels.domain.model.CollectionsPage> =
        com.ai.tinymodels.core.common.AppResult.Error(com.ai.tinymodels.core.common.AppError.Unknown("not stubbed"))

    override suspend fun verifyCollection(collection: com.ai.tinymodels.domain.model.ModelCollection): Boolean? = null

    override fun observeDownloadedModels(): Flow<List<DownloadedModel>> =
        MutableStateFlow(emptyList())

    override suspend fun deleteDownloadedModel(modelId: String) {
        deletedModels.add(modelId)
    }

    override suspend fun listModels(
        search: String?,
        filter: ModelFilter,
        feed: com.ai.tinymodels.domain.model.ModelFeed,
        tag: String?,
        limit: Int
    ): AppResult<CatalogPage> = throw NotImplementedError()
    override suspend fun getModelTagTypes(): AppResult<Map<String, List<String>>> = AppResult.Success(emptyMap())
    override suspend fun getModelFileSizes(modelId: String): AppResult<Map<String, Long>> = AppResult.Success(emptyMap())
    override suspend fun getModelDetails(modelId: String): AppResult<ModelDetails> =
        throw NotImplementedError()
    override suspend fun getDownloadedModel(modelId: String): DownloadedModel? = null
    override fun observeModelFiles(modelId: String): Flow<List<DownloadedModelFile>> = modelFiles
    override fun observePausedFiles(): Flow<List<DownloadedModelFile>> = pausedFiles
    override fun observeUnfinishedFiles(): Flow<List<DownloadedModelFile>> = pausedFiles
    override suspend fun getModelFile(modelId: String, fileName: String): DownloadedModelFile? =
        modelFiles.value.firstOrNull { it.modelId == modelId && it.fileName == fileName }
    override suspend fun getDownloadedFileForModel(modelId: String): DownloadedModelFile? = null
    override suspend fun getLastDownloadedModel(): DownloadedModel? = null
    override suspend fun preRegisterModel(model: ModelDetails) {}
    override suspend fun updateFileStatus(
        modelId: String,
        fileName: String,
        status: FileDownloadStatus,
        sizeBytes: Long?,
        localPath: String?,
        error: String?
    ) {
        statusUpdates += "$modelId/$fileName" to status
        modelFiles.value = modelFiles.value.map {
            if (it.modelId == modelId && it.fileName == fileName) {
                it.copy(
                    status = status,
                    sizeBytes = sizeBytes ?: it.sizeBytes,
                    localPath = localPath ?: it.localPath,
                    error = error ?: it.error
                )
            } else {
                it
            }
        }
    }
    override suspend fun deleteModelFile(modelId: String, fileName: String) {}
    override suspend fun exportModelFile(
        modelId: String,
        fileName: String,
        destinationUri: Uri
    ): AppResult<Uri> = AppResult.Error(AppError.Unknown("not stubbed"))
    override suspend fun importModel(
        sourceUri: Uri,
        onProgress: (bytesCopied: Long, totalBytes: Long) -> Unit
    ): AppResult<DownloadedModel> =
        AppResult.Error(AppError.Unknown("not stubbed"))
}
