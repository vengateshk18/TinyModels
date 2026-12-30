package com.ai.tinymodels.feature.models

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.AppError
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.fakeStringContext
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.CatalogPage
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelDetails
import com.ai.tinymodels.domain.model.ModelFilter
import com.ai.tinymodels.domain.model.ModelSummary
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.Executors

/**
 * Feature tests for [DownloadedFileDetailViewModel]: loading, chat gating,
 * per-file export reporting and delete/parent cleanup.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadedFileDetailViewModelTest {

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var repo: FakeFileDetailRepository
    private val modelManager = mockk<ModelManager>(relaxed = true)
    private val settingsRepository = mockk<SettingsRepository>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        repo = FakeFileDetailRepository()
        every { modelManager.loadedModelId } returns null
        every { modelManager.isAppServerReserved } returns false
        io.mockk.coEvery { modelManager.withStorageAccess(any(), any()) } coAnswers {
            secondArg<suspend () -> Unit>().invoke()
            true
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun row(fileName: String, status: FileDownloadStatus = FileDownloadStatus.DOWNLOADED) =
        DownloadedModelFile(
            modelId = "m",
            fileName = fileName,
            status = status,
            sizeBytes = 10L,
            localPath = temp.root.absolutePath,
            error = null
        )

    private val context = fakeStringContext()

    private fun vm(fileName: String) = DownloadedFileDetailViewModel(
        context,
        SavedStateHandle(mapOf("modelId" to "m", "fileName" to fileName)),
        repo,
        settingsRepository,
        modelManager
    )

    private suspend fun awaitLoaded(viewModel: DownloadedFileDetailViewModel) {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 5_000) {
            if (!viewModel.uiState.value.isLoading) return
            delay(50)
        }
        error("Timed out waiting for file load")
    }

    private suspend fun awaitMessage(viewModel: DownloadedFileDetailViewModel): String {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 5_000) {
            viewModel.uiState.value.exportMessage?.let { return it }
            delay(50)
        }
        error("Timed out waiting for export message")
    }

    @Test
    fun `loads file info`() = runBlocking {
        temp.newFile("f.litertlm")
        repo.files["f.litertlm"] = row("f.litertlm")
        val viewModel = vm("f.litertlm")

        awaitLoaded(viewModel)
        assertEquals("f.litertlm", viewModel.uiState.value.fileInfo?.fileName)
        assertNull(viewModel.uiState.value.error)
    }

    @Test
    fun `missing db row reports error`() = runBlocking {
        val viewModel = vm("nope.litertlm")

        awaitLoaded(viewModel)
        assertEquals(R.string.downloaded_file_error_not_found.toString(), viewModel.uiState.value.error)
    }

    @Test
    fun `start chat navigates when file exists`() = runBlocking {
        temp.newFile("f.litertlm")
        repo.files["f.litertlm"] = row("f.litertlm")
        val viewModel = vm("f.litertlm")
        awaitLoaded(viewModel)

        var navigated: String? = null
        viewModel.onStartChat { navigated = it }
        assertEquals("m", navigated)
    }

    @Test
    fun `start chat blocked when file gone from disk`() = runBlocking {
        repo.files["gone.litertlm"] = row("gone.litertlm")
        val viewModel = vm("gone.litertlm")
        awaitLoaded(viewModel)

        var navigated: String? = null
        viewModel.onStartChat { navigated = it }
        assertNull(navigated)
        assertTrue(
            viewModel.uiState.value.loadModelError
                ?.contains(R.string.downloaded_file_error_not_on_disk.toString()) == true
        )
    }

    @Test
    fun `export success reports file name`() = runBlocking {
        temp.newFile("f.litertlm")
        repo.files["f.litertlm"] = row("f.litertlm")
        repo.exportResult = AppResult.Success(mockk<Uri>())
        val viewModel = vm("f.litertlm")
        awaitLoaded(viewModel)

        viewModel.exportFile(mockk<Uri>())
        assertEquals(
            "${R.string.downloaded_file_exported}(f.litertlm)",
            awaitMessage(viewModel)
        )

        viewModel.consumeExportMessage()
        assertNull(viewModel.uiState.value.exportMessage)
    }

    @Test
    fun `export failure reports error`() = runBlocking {
        temp.newFile("f.litertlm")
        repo.files["f.litertlm"] = row("f.litertlm")
        repo.exportResult = AppResult.Error(AppError.Unknown("denied"))
        val viewModel = vm("f.litertlm")
        awaitLoaded(viewModel)

        viewModel.exportFile(mockk<Uri>())
        assertTrue(awaitMessage(viewModel).startsWith(R.string.downloaded_file_export_failed.toString()))
    }

    @Test
    fun `delete delivers the navigation callback on the main dispatcher`() = runBlocking {
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { mainDispatcher ->
            Dispatchers.setMain(mainDispatcher)
            try {
                val name = "f.litertlm"
                temp.newFile(name)
                repo.files[name] = row(name)
                val viewModel = vm(name)
                awaitLoaded(viewModel)
                val mainThread = withContext(Dispatchers.Main) { Thread.currentThread() }
                val callbackThread = CompletableDeferred<Thread>()

                viewModel.onDelete { callbackThread.complete(Thread.currentThread()) }

                assertEquals(mainThread, withTimeout(2_000) { callbackThread.await() })
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    @Test
    fun `a file that cannot be deleted stays in the library without a success callback`() = runBlocking {
        val name = "f.litertlm"
        File(temp.newFolder(name), "child").writeText("keeps the directory from being deleted")
        repo.files[name] = row(name)
        val viewModel = vm(name)
        awaitLoaded(viewModel)
        val success = MutableStateFlow(false)

        viewModel.onDelete { success.value = true }

        val (state, completed) = withTimeout(2_000) {
            combine(viewModel.uiState, success, ::Pair).first { (ui, done) ->
                (ui.deleteError != null && !ui.isDeleting) || done
            }
        }
        assertEquals(false, completed)
        assertEquals(false, state.isDeleting)
        assertTrue(repo.deletedFiles.isEmpty())
    }

    @Test
    fun `delete removes file from disk and db`() = runBlocking {
        temp.newFile("f.litertlm")
        repo.files["f.litertlm"] = row("f.litertlm")
        repo.remainingFiles = emptyList()
        val viewModel = vm("f.litertlm")
        awaitLoaded(viewModel)

        var done = false
        viewModel.onDelete { done = true }

        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 5_000) {
            if (done) break
            delay(50)
        }
        assertTrue(done)
        assertTrue(repo.deletedFiles.contains("f.litertlm"))
        assertTrue(!File(temp.root, "f.litertlm").exists())
    }

    private suspend fun deleteWithReader(vararg others: String): FakeFileDetailRepository {
        val names = listOf("see.gguf", "mmproj-see.gguf") + others
        names.forEach { temp.newFile(it); repo.files[it] = row(it) }
        repo.remainingFiles = names.map(::row)
        val viewModel = vm("see.gguf")
        awaitLoaded(viewModel)
        withTimeout(2_000) { viewModel.uiState.first { !it.ggufMetaLoading } }
        val done = CompletableDeferred<Unit>()
        viewModel.onDelete { done.complete(Unit) }
        withTimeout(5_000) { done.await() }
        return repo
    }

    @Test
    fun `the photo reader goes with the only model that needs it`() = runBlocking {
        assertEquals(setOf("see.gguf", "mmproj-see.gguf"), deleteWithReader().deletedFiles.toSet())
        assertTrue(!File(temp.root, "mmproj-see.gguf").exists())
    }

    @Test
    fun `the photo reader stays for another version of the model`() = runBlocking {
        assertEquals(listOf("see.gguf"), deleteWithReader("see-q8.gguf").deletedFiles)
        assertTrue(File(temp.root, "mmproj-see.gguf").exists())
    }

    @Test
    fun `delete removes parent when no downloaded files remain`() = runBlocking {
        temp.newFile("f.litertlm")
        repo.files["f.litertlm"] = row("f.litertlm")
        repo.remainingFiles = emptyList()
        val viewModel = vm("f.litertlm")
        awaitLoaded(viewModel)

        var done = false
        viewModel.onDelete { done = true }
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 5_000) {
            if (done) break
            delay(50)
        }
        assertTrue(repo.deletedParents.contains("m"))
    }

    @Test
    fun `delete keeps parent when other downloaded files remain`() = runBlocking {
        temp.newFile("f.litertlm")
        repo.files["f.litertlm"] = row("f.litertlm")
        repo.remainingFiles = listOf(row("other.litertlm"))
        val viewModel = vm("f.litertlm")
        awaitLoaded(viewModel)

        var done = false
        viewModel.onDelete { done = true }
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 5_000) {
            if (done) break
            delay(50)
        }
        assertTrue(repo.deletedParents.isEmpty())
        coVerify(exactly = 0) { modelManager.unloadModel() }
    }
}

/** In-memory ModelRepository fake for the file-detail screen. */
private class FakeFileDetailRepository : ModelRepository {
    val files = mutableMapOf<String, DownloadedModelFile>()
    val deletedFiles = mutableListOf<String>()
    val deletedParents = mutableListOf<String>()
    var remainingFiles: List<DownloadedModelFile> = emptyList()
    var exportResult: AppResult<Uri> = AppResult.Error(AppError.Unknown("not stubbed"))

    override suspend fun getModelFile(modelId: String, fileName: String): DownloadedModelFile? =
        files[fileName]

    override suspend fun deleteModelFile(modelId: String, fileName: String) {
        deletedFiles.add(fileName)
        files.remove(fileName)
    }

    override fun observeModelFiles(modelId: String): Flow<List<DownloadedModelFile>> =
        MutableStateFlow(remainingFiles)

    override suspend fun deleteDownloadedModel(modelId: String) {
        deletedParents.add(modelId)
    }

    override suspend fun exportModelFile(
        modelId: String,
        fileName: String,
        destinationUri: Uri
    ): AppResult<Uri> = exportResult

    
    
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
    override fun observeDownloadedFiles(): Flow<List<DownloadedModelFile>> =
        MutableStateFlow(emptyList())
    override fun observePausedFiles(): Flow<List<DownloadedModelFile>> =
        MutableStateFlow(emptyList())
    override fun observeUnfinishedFiles(): Flow<List<DownloadedModelFile>> =
        MutableStateFlow(emptyList())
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
    ) {}
    override suspend fun importModel(
        sourceUri: Uri,
        onProgress: (bytesCopied: Long, totalBytes: Long) -> Unit
    ): AppResult<DownloadedModel> =
        AppResult.Error(AppError.Unknown("not stubbed"))
}
