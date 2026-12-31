package com.ai.tinymodels.feature.home

import android.app.ActivityManager
import android.content.Context
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.domain.model.ChatSummary
import com.ai.tinymodels.domain.model.ChatActivityEntry
import com.ai.tinymodels.domain.model.DownloadedModel
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.model.ModelDetails
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.domain.model.CatalogPage
import com.ai.tinymodels.domain.model.ModelFilter
import com.ai.tinymodels.domain.repository.ChatRepository
import com.ai.tinymodels.domain.repository.ModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.domain.usecase.model.DownloadModelUseCase
import com.ai.tinymodels.domain.usecase.model.DownloadPaths
import com.ai.tinymodels.domain.usecase.model.DownloadState
import com.ai.tinymodels.domain.usecase.model.DownloadStatus
import com.ai.tinymodels.feature.home.model.HomeUiState
import com.ai.tinymodels.feature.home.model.DayActivityStats
import com.ai.tinymodels.feature.home.model.RecommendedModel
import io.mockk.coVerify
import io.mockk.verify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Feature tests for [HomeViewModel]: dashboard assembly from the
 * repository layer (models, files, usage stats, last chat).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val modelRepo = FakeHomeModelRepository()
    private val imageModels = mockk<com.ai.tinymodels.data.imagegen.ImageModelRepository>(relaxed = true).also { repository ->
        io.mockk.coEvery { repository.importIfRecognized(any(), any(), any()) } returns null
    }
    private val chatRepo = FakeHomeChatRepository()
    private val settingsRepo = FakeHomeSettingsRepository()
    private val downloadUseCase = mockk<DownloadModelUseCase>(relaxed = true)
    private val context = mockk<Context>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        every { context.filesDir } returns temp.root
        every { downloadUseCase.observeActiveDownloads() } returns kotlinx.coroutines.flow.flowOf(emptyList())
        every { context.getSystemService(Context.ACTIVITY_SERVICE) } returns
            mockk<ActivityManager>(relaxed = true)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun vm() = HomeViewModel(context, modelRepo, chatRepo, settingsRepo, downloadUseCase,
        com.ai.tinymodels.feature.models.LocalModelImporter(context, imageModels, modelRepo))

    private suspend fun awaitDashboard(): HomeUiState.Dashboard {
        val viewModel = vm()
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 10_000) {
            val state = viewModel.uiState.value
            if (state is HomeUiState.Dashboard) return state
            delay(50)
        }
        error("Timed out waiting for Dashboard, got ${viewModel.uiState.value}")
    }

    /** Waits until [predicate] holds for [viewModel]'s dashboard state. */
    private suspend fun awaitDashboardOf(
        viewModel: HomeViewModel,
        predicate: (HomeUiState.Dashboard) -> Boolean
    ): HomeUiState.Dashboard {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 10_000) {
            val state = viewModel.uiState.value
            if (state is HomeUiState.Dashboard && predicate(state)) return state
            delay(50)
        }
        error("Timed out waiting for dashboard to satisfy predicate, got ${viewModel.uiState.value}")
    }

    @Test
    fun `dashboard lists models newest first with sizes`() = runBlocking {
        modelRepo.models.value = listOf(
            DownloadedModel("old/m", "old", null, null, "/tmp", 100L),
            DownloadedModel("new/m", "new", null, null, "/tmp", 200L)
        )
        modelRepo.files.value = listOf(
            DownloadedModelFile(
                "old/m", "a.litertlm", FileDownloadStatus.DOWNLOADED,
                100L, "/tmp", null
            ),
            DownloadedModelFile(
                "new/m", "b.litertlm", FileDownloadStatus.DOWNLOADED,
                300L, "/tmp", null
            ),
            DownloadedModelFile(
                "new/m", "c.litertlm", FileDownloadStatus.DOWNLOADED,
                100L, "/tmp", null
            )
        )

        val dashboard = awaitDashboard()

        assertEquals(listOf("new/m", "old/m"), dashboard.models.map { it.modelId })
        assertEquals(400L, dashboard.models.first().sizeBytes)
        assertEquals(2, dashboard.models.first().fileCount)
    }

    @Test
    fun `dashboard aggregates usage stats and last chat`() = runBlocking {
        modelRepo.models.value = listOf(
            DownloadedModel("m", "a", null, null, "/tmp", 1L)
        )
        modelRepo.files.value = listOf(
            DownloadedModelFile(
                "m", "a.litertlm", FileDownloadStatus.DOWNLOADED,
                400L, "/tmp", null
            )
        )

        val dashboard = awaitDashboard()

        assertEquals(3, dashboard.usage.totalChats)
        assertEquals(50, dashboard.usage.totalMessages)
        assertEquals(1_000L, dashboard.usage.totalTokens)
        assertEquals("chat-1", dashboard.lastChat?.id)
        assertEquals(2.5f, dashboard.tokensPerSecond)
        assertEquals(400L, dashboard.storage.modelBytes)
    }

    @Test
    fun `dashboard marks last used model`() = runBlocking {
        settingsRepo.lastUsedModelId = "b/m"
        modelRepo.models.value = listOf(
            DownloadedModel("a/m", "a", null, null, "/tmp", 100L),
            DownloadedModel("b/m", "b", null, null, "/tmp", 200L)
        )
        modelRepo.lastUsedFile = DownloadedModelFile(
            "b/m", "b.litertlm", FileDownloadStatus.DOWNLOADED, 10L, "/tmp", null
        )

        val dashboard = awaitDashboard()

        assertEquals("b/m", dashboard.lastUsedModel?.modelId)
        assertEquals("b.litertlm", dashboard.lastUsedFileName)
        assertTrue(dashboard.models.single { it.modelId == "b/m" }.isLastUsed)
    }

    /**
     * Fresh-install flow: the very first model was just downloaded and never
     * opened. The launchpad card must show THAT model ("Create a chat with
     * …") — not a generic "Your model" placeholder.
     */
    @Test
    fun `dashboard falls back to the newest downloaded model when nothing was last used`() = runBlocking {
        modelRepo.models.value = listOf(
            DownloadedModel("old/m", "old", null, null, "/tmp", 100L),
            DownloadedModel("new/m", "new", null, null, "/tmp", 200L)
        )
        modelRepo.fileByModel["new/m"] = DownloadedModelFile(
            "new/m", "new.litertlm", FileDownloadStatus.DOWNLOADED, 300L, "/tmp", null
        )

        val dashboard = awaitDashboard()

        assertEquals("new/m", dashboard.lastUsedModel?.modelId)
        assertEquals("new.litertlm", dashboard.lastUsedFileName)
        // Nothing has been chatted with yet, so no row is chip-marked — the
        // launch-card fallback is independent of the "last used" badge.
        assertTrue(dashboard.models.none { it.isLastUsed })
    }

    /**
     * Returning to Home after creating chats elsewhere must reflect the new
     * state — chat activity is a refresh trigger just like downloads are.
     */
    @Test
    fun `dashboard picks up newly created chats without touching model downloads`() = runBlocking {
        modelRepo.models.value = listOf(
            DownloadedModel("m", "m", null, null, "/tmp", 1L)
        )
        modelRepo.files.value = listOf(
            DownloadedModelFile("m", "a.litertlm", FileDownloadStatus.DOWNLOADED, 400L, "/tmp", null)
        )
        // ONE ViewModel across the whole test — the Home tab survives tab
        // switches, so a second instance would mask the staleness under test.
        val viewModel = vm()
        val dashboard1 = awaitDashboardOf(viewModel) { it.lastChat?.id == "chat-1" }
        assertEquals("chat-1", dashboard1.lastChat?.id)

        // A chat is created in the Chat tab while Home is in the background
        // (downloads did NOT change — the models flow never re-emits).
        chatRepo.summaries.value = listOf(
            ChatSummary("chat-2", "Second", "m", "hello", 456L)
        )

        val dashboard2 = awaitDashboardOf(viewModel) { it.lastChat?.id == "chat-2" }
        assertEquals("chat-2", dashboard2.lastChat?.id)
    }

    @Test
    fun `first time recommendation uses actual available RAM not total RAM times 45 percent`() = runBlocking {
        val am = mockk<ActivityManager>()
        every { am.getMemoryInfo(any()) } answers {
            firstArg<ActivityManager.MemoryInfo>().apply {
                totalMem = 8_000L * 1024 * 1024
                availMem = 3_000L * 1024 * 1024
            }
        }
        every { context.getSystemService(Context.ACTIVITY_SERVICE) } returns am

        val viewModel = vm()
        awaitFirstTime(viewModel)

        val state = viewModel.uiState.value as HomeUiState.FirstTime
        assertEquals(3_000L, state.device.availableRamMb)
        assertEquals(3_000L, state.device.availableRamForAiMb)
    }

    @Test
    fun `first run reports free storage in the context of total device storage`() = runBlocking {
        io.mockk.mockkConstructor(android.os.StatFs::class)
        try {
            every { anyConstructed<android.os.StatFs>().blockCountLong } returns 16_777_216L
            every { anyConstructed<android.os.StatFs>().availableBlocksLong } returns 4_194_304L
            every { anyConstructed<android.os.StatFs>().blockSizeLong } returns 4096L

            val viewModel = vm()
            awaitFirstTime(viewModel)

            val state = viewModel.uiState.value as HomeUiState.FirstTime
            assertEquals(16_384L, state.device.freeStorageMb)
            assertEquals(65_536L, state.device.freeStorageMb + state.device.usedStorageMb)
        } finally {
            io.mockk.unmockkConstructor(android.os.StatFs::class)
        }
    }

    @Test
    fun `first run uses the device capability to select a fitting default`() = runBlocking {
        io.mockk.mockkConstructor(android.os.StatFs::class)
        try {
            every { anyConstructed<android.os.StatFs>().availableBlocksLong } returns 2_000_000L
            every { anyConstructed<android.os.StatFs>().blockSizeLong } returns 4096L
            every { downloadUseCase.observeExistingFile(any(), any()) } returns null
            val cases = listOf(
                Triple(3_000L, 1_200L, "LFM2.5-350M_int4.litertlm"),
                Triple(6_000L, 4_200L, "LFM2.5-1.2B-Instruct_int4_gpu.litertlm"),
                Triple(8_000L, 4_200L, "gemma-4-E2B-it.litertlm"),
                Triple(12_000L, 6_000L, "gemma-4-E2B-it.litertlm")
            )
            for ((totalMb, availableMb, expected) in cases) {
                val manager = mockk<ActivityManager>()
                every { manager.getMemoryInfo(any()) } answers {
                    firstArg<ActivityManager.MemoryInfo>().apply {
                        totalMem = totalMb * 1024 * 1024
                        availMem = availableMb * 1024 * 1024
                    }
                }
                every { context.getSystemService(Context.ACTIVITY_SERVICE) } returns manager
                val viewModel = vm()
                awaitFirstTime(viewModel)
                val state = viewModel.uiState.value as HomeUiState.FirstTime
                assertEquals("Device with $totalMb MB total RAM", expected, state.recommended?.fileName)
            }
        } finally {
            io.mockk.unmockkConstructor(android.os.StatFs::class)
        }
    }

    @Test
    fun `reopening first run restores a paused alternative instead of replacing it with the default`() = runBlocking {
        val model = RecommendedModels.LIQUID_350M
        modelRepo.allFiles.value = listOf(
            DownloadedModelFile(model.modelId, model.fileName, FileDownloadStatus.PAUSED, model.sizeBytes, null, null)
        )
        every { downloadUseCase.observeExistingFile(any(), any()) } returns null
        every { downloadUseCase.partialBytes(model.modelId, model.fileName) } returns 7_000_000L

        val viewModel = vm()
        val restored = kotlinx.coroutines.withTimeoutOrNull(2_000) {
            viewModel.recommendedDownload.first { it?.status == DownloadStatus.PAUSED }
        }

        assertEquals(7_000_000L, restored?.downloadedBytes)
    }

    @Test
    fun `deleting the only installed model reopens setup without the completed download`() = runBlocking {
        val model = RecommendedModels.LIQUID_350M
        every { downloadUseCase.observeExistingFile(any(), any()) } returns null
        every { downloadUseCase.executeFile(any(), any(), any(), any()) } returns
            kotlinx.coroutines.flow.flowOf(DownloadState(status = DownloadStatus.COMPLETED))
        val viewModel = vm()
        awaitFirstTime(viewModel)
        viewModel.downloadRecommended(model)
        awaitVerify { assertEquals(DownloadStatus.COMPLETED, viewModel.recommendedDownload.value?.status) }

        modelRepo.models.value = listOf(DownloadedModel(model.modelId, "litert-community", null, null, "/tmp", 1L))
        awaitDashboardOf(viewModel) { it.models.isNotEmpty() }
        modelRepo.models.value = emptyList()
        awaitFirstTime(viewModel)

        assertNull(viewModel.downloadModel.value)
        assertNull(viewModel.recommendedDownload.value)
    }

    @Test
    fun `gguf recommended download does not hardcode litertlm`() = runBlocking {
        every { downloadUseCase.observeExistingFile(any(), any()) } returns null
        every { downloadUseCase.executeFile(any(), any(), any(), any()) } returns kotlinx.coroutines.flow.emptyFlow()

        val viewModel = vm()
        viewModel.downloadRecommended(RecommendedModels.LEGACY_QWEN_4B)

        awaitVerify {
            coVerify {
                downloadUseCase.executeFile(
                    match { details ->
                        details.libraryName == "llama.cpp" &&
                            details.siblings == listOf(RecommendedModels.LEGACY_QWEN_4B.fileName)
                    },
                    RecommendedModels.LEGACY_QWEN_4B.fileName,
                    RecommendedModels.LEGACY_QWEN_4B.sizeBytes,
                    any()
                )
            }
        }
    }


    @Test
    fun `pausing recommended download keeps the partial card and marks the row paused`() = runBlocking {
        val model = RecommendedModels.LEGACY_QWEN_4B
        every { downloadUseCase.observeExistingFile(any(), any()) } returns null
        every { downloadUseCase.executeFile(any(), any(), any(), any()) } returns kotlinx.coroutines.flow.flowOf(
            DownloadState(status = DownloadStatus.DOWNLOADING, progress = 0.4f, downloadedBytes = 40L, totalBytes = 100L, bytesPerSecond = 10L)
        )
        val viewModel = vm()
        viewModel.downloadRecommended(model)
        awaitVerify { assertEquals(DownloadStatus.DOWNLOADING, viewModel.recommendedDownload.value?.status) }

        viewModel.pauseRecommendedDownload(model)

        assertEquals(DownloadStatus.PAUSED, viewModel.recommendedDownload.value?.status)
        assertEquals(0L, viewModel.recommendedDownload.value?.bytesPerSecond)
        verify { downloadUseCase.cancelFile(model.modelId, model.fileName) }
        awaitVerify {
            assertTrue(modelRepo.statusUpdates.any { it == "${model.modelId}/${model.fileName}" to FileDownloadStatus.PAUSED })
        }
    }

    @Test
    fun `resuming recommended download re-enqueues from the partial file`() = runBlocking {
        val model = RecommendedModels.LEGACY_QWEN_4B
        every { downloadUseCase.observeExistingFile(any(), any()) } returns null
        every { downloadUseCase.executeFile(any(), any(), any(), any()) } returns kotlinx.coroutines.flow.flowOf(
            DownloadState(status = DownloadStatus.DOWNLOADING, progress = 0.1f)
        )
        val viewModel = vm()

        viewModel.resumeRecommendedDownload(model)

        awaitVerify {
            coVerify {
                downloadUseCase.executeFile(any(), model.fileName, model.sizeBytes, true)
            }
        }
    }

    @Test
    fun `resuming does not surface a false download failed snackbar`() = runBlocking {
        val model = RecommendedModels.LEGACY_QWEN_4B
        every { downloadUseCase.observeExistingFile(any(), any()) } returns null
        every { downloadUseCase.executeFile(any(), any(), any(), any()) } returnsMany listOf(
            kotlinx.coroutines.flow.flow {
                emit(DownloadState(status = DownloadStatus.DOWNLOADING, progress = 0.2f))
                kotlinx.coroutines.awaitCancellation()
            },
            kotlinx.coroutines.flow.flowOf(
                DownloadState(status = DownloadStatus.DOWNLOADING, progress = 0.25f)
            )
        )
        val viewModel = vm()
        viewModel.downloadRecommended(model)
        awaitVerify { assertEquals(DownloadStatus.DOWNLOADING, viewModel.recommendedDownload.value?.status) }

        viewModel.resumeRecommendedDownload(model)

        delay(200)
        assertEquals(null, viewModel.error.value)
        assertEquals(DownloadStatus.DOWNLOADING, viewModel.recommendedDownload.value?.status)
    }

    @Test
    fun `paused recommended download is restored when home reloads`() = runBlocking {
        io.mockk.mockkConstructor(android.os.StatFs::class)
        try {
            every { anyConstructed<android.os.StatFs>().availableBlocksLong } returns 2_000_000L
            every { anyConstructed<android.os.StatFs>().blockSizeLong } returns 4096L
            val am = mockk<ActivityManager>(relaxed = true)
            every { am.getMemoryInfo(any()) } answers {
                val mi = firstArg<ActivityManager.MemoryInfo>()
                mi.availMem = 12L * 1024 * 1024 * 1024
                mi.totalMem = 16L * 1024 * 1024 * 1024
            }
            every { context.getSystemService(Context.ACTIVITY_SERVICE) } returns am
            every { context.getSystemService(ActivityManager::class.java) } returns am

            val model = RecommendedModels.LEGACY_QWEN_4B
            modelRepo.allFiles.value = listOf(
                DownloadedModelFile(model.modelId, model.fileName, FileDownloadStatus.PAUSED, model.sizeBytes, "/tmp", null)
            )
            every { downloadUseCase.observeExistingFile(any(), any()) } returns null
            every { downloadUseCase.partialBytes(model.modelId, model.fileName) } returns 20_000_000L

            val viewModel = vm()
            awaitFirstTime(viewModel)

            awaitVerify {
                val d = viewModel.recommendedDownload.value
                assertEquals(DownloadStatus.PAUSED, d?.status)
                assertEquals(20_000_000L, d?.downloadedBytes)
                assertEquals(model.sizeBytes, d?.totalBytes)
            }
        } finally {
            io.mockk.unmockkConstructor(android.os.StatFs::class)
        }
    }

    @Test
    fun `external pause is reflected on home instead of resetting to download`() = runBlocking {
        val model = RecommendedModels.LEGACY_QWEN_4B
        modelRepo.allFiles.value = listOf(
            DownloadedModelFile(model.modelId, model.fileName, FileDownloadStatus.PAUSED, model.sizeBytes, "/tmp", null)
        )
        every { downloadUseCase.partialBytes(model.modelId, model.fileName) } returns 20_000_000L
        every { downloadUseCase.observeExistingFile(any(), any()) } returns null
        val states = kotlinx.coroutines.flow.MutableSharedFlow<DownloadState>(replay = 1)
        every { downloadUseCase.executeFile(any(), any(), any(), any()) } returns states
        states.emit(DownloadState(status = DownloadStatus.DOWNLOADING, progress = 0.2f, downloadedBytes = 20_000_000L, totalBytes = model.sizeBytes))

        val viewModel = vm()
        viewModel.downloadRecommended(model)
        awaitVerify { assertEquals(DownloadStatus.DOWNLOADING, viewModel.recommendedDownload.value?.status) }

        // External pause (e.g. Downloaded screen): worker is cancelled, DB row is PAUSED.
        states.emit(DownloadState(status = DownloadStatus.IDLE))

        awaitVerify {
            val d = viewModel.recommendedDownload.value
            assertEquals(DownloadStatus.PAUSED, d?.status)
            assertEquals(20_000_000L, d?.downloadedBytes)
            assertEquals(model.sizeBytes, d?.totalBytes)
        }
    }

    @Test
    fun `cancelling recommended download discards the partial file and clears the card`() = runBlocking {
        val model = RecommendedModels.LEGACY_QWEN_4B
        every { downloadUseCase.observeExistingFile(any(), any()) } returns null
        every { downloadUseCase.executeFile(any(), any(), any(), any()) } returns kotlinx.coroutines.flow.flowOf(
            DownloadState(status = DownloadStatus.DOWNLOADING, progress = 0.4f)
        )
        val viewModel = vm()
        viewModel.downloadRecommended(model)
        awaitVerify { assertEquals(DownloadStatus.DOWNLOADING, viewModel.recommendedDownload.value?.status) }

        viewModel.cancelRecommendedDownload(model)

        assertEquals(null, viewModel.recommendedDownload.value)
        awaitVerify {
            coVerify { downloadUseCase.discardPartial(model.modelId, model.fileName) }
            assertTrue(modelRepo.statusUpdates.any { it == "${model.modelId}/${model.fileName}" to FileDownloadStatus.NOT_DOWNLOADED })
        }
    }
    @Test
    fun `dashboard leaves the context window unknown instead of fabricating 2048`() = runBlocking {
        modelRepo.models.value = listOf(DownloadedModel("m", "m", null, null, "/tmp", 1L))

        val dashboard = awaitDashboard()

        assertNull(dashboard.lastChat?.contextTokens)
    }

    @Test
    fun `Continue selects the last active chat even when an older chat is pinned`() = runBlocking {
        modelRepo.models.value = listOf(DownloadedModel("m", "m", null, null, "/tmp", 1L))
        chatRepo.summaries.value = listOf(
            ChatSummary("old", "Old", "m", "a", 100L, isPinned = true),
            ChatSummary("newest", "Newest", "m", "b", 300L),
            ChatSummary("middle", "Middle", "m", "c", 200L)
        )

        val dashboard = awaitDashboard()

        assertEquals("newest", dashboard.lastChat?.id)
        assertEquals("Newest", dashboard.lastChat?.title)
    }

    @Test
    fun `Continue shows the last message preview`() = runBlocking {
        modelRepo.models.value = listOf(DownloadedModel("m", "m", null, null, "/tmp", 1L))
        chatRepo.summaries.value = listOf(
            ChatSummary("c", "Title", "m", "The last thing it said", 100L)
        )

        val dashboard = awaitDashboard()

        assertEquals("The last thing it said", dashboard.lastChat?.preview)
    }

    @Test
    fun `dashboard maps each model's file format`() = runBlocking {
        modelRepo.models.value = listOf(DownloadedModel("m", "m", null, null, "/tmp", 1L))
        modelRepo.files.value = listOf(
            DownloadedModelFile(
                "m", "a.gguf", FileDownloadStatus.DOWNLOADED,
                400L, "/tmp", null, format = ModelFormat.GGUF
            )
        )

        val dashboard = awaitDashboard()

        assertEquals(ModelFormat.GGUF, dashboard.models.single().format)
    }

    @Test
    fun `dashboard buckets chat activity into the last seven days`() = runBlocking {
        modelRepo.models.value = listOf(DownloadedModel("m", "m", null, null, "/tmp", 1L))
        val day = 86_400_000L
        val now = System.currentTimeMillis()
        chatRepo.activityEntries = listOf(now, now - day, now - 2 * day, now - 8 * day)
            .map { ChatActivityEntry("chat-a", it, isUserMessage = true) }

        val dashboard = awaitDashboard()

        assertEquals(7, dashboard.usage.weekCounts.size)
        assertEquals(3, dashboard.usage.weekCounts.sum())
        assertEquals(3, dashboard.usage.streakDays)
    }

    @Test
    fun `dashboard exposes the four recap totals for today`() = runBlocking {
        modelRepo.models.value = listOf(DownloadedModel("m", "m", null, null, "/tmp", 1L))
        val now = System.currentTimeMillis()
        chatRepo.activityEntries = listOf(
            ChatActivityEntry("chat-a", now, isUserMessage = true),
            ChatActivityEntry("chat-a", now, isUserMessage = true),
            ChatActivityEntry("chat-a", now, isUserMessage = false, estimatedTokens = 837, hasWebSources = true)
        )

        val dashboard = awaitDashboard()

        assertEquals(DayActivityStats(messagesSent = 2, chatsUsed = 1, estimatedTokens = 837, repliesWithSources = 1), dashboard.usage.weekActivity.last())
    }

    @Test
    fun `dashboard exposes the full favourite model id`() = runBlocking {
        modelRepo.models.value = listOf(DownloadedModel("m", "m", null, null, "/tmp", 1L))
        chatRepo.favoriteModelIdValue = "org/favourite-model"

        val dashboard = awaitDashboard()

        assertEquals("org/favourite-model", dashboard.usage.favoriteModelId)
    }

    @Test
    fun `dashboard exposes whether web search is available`() = runBlocking {
        modelRepo.models.value = listOf(DownloadedModel("m", "m", null, null, "/tmp", 1L))
        settingsRepo.settingsValue = com.ai.tinymodels.domain.model.AppSettings(webSearchEnabled = false)

        val dashboard = awaitDashboard()

        assertFalse(dashboard.webSearchAvailable)
    }

    @Test
    fun `dashboard updates web search when only settings change`() = runBlocking {
        modelRepo.models.value = listOf(DownloadedModel("m", "m", null, null, "/tmp", 1L))
        val viewModel = vm()
        awaitDashboardOf(viewModel) { it.webSearchAvailable }

        settingsRepo.settingsValue = settingsRepo.settingsValue.copy(webSearchEnabled = false)

        val updated = kotlinx.coroutines.withTimeoutOrNull(2_000) {
            viewModel.uiState.first { it is HomeUiState.Dashboard && !it.webSearchAvailable }
        }
        assertTrue("Web Search should update without chat or model activity", updated is HomeUiState.Dashboard)
    }

    @Test
    fun `dashboard updates storage when one file of an existing model is removed`() = runBlocking {
        modelRepo.models.value = listOf(DownloadedModel("m", "m", null, null, "/tmp", 1L))
        val a = DownloadedModelFile("m", "a.litertlm", FileDownloadStatus.DOWNLOADED, 400L, "/tmp", null)
        val b = DownloadedModelFile("m", "b.litertlm", FileDownloadStatus.DOWNLOADED, 600L, "/tmp", null)
        modelRepo.files.value = listOf(a, b)
        val viewModel = vm()
        awaitDashboardOf(viewModel) { it.storage.modelBytes == 1_000L }

        modelRepo.files.value = listOf(a)

        val updated = kotlinx.coroutines.withTimeoutOrNull(2_000) {
            viewModel.uiState.first { it is HomeUiState.Dashboard && it.storage.modelBytes == 400L }
        }
        assertEquals(1, (updated as? HomeUiState.Dashboard)?.models?.single()?.fileCount)
    }

    @Test
    fun `import model delegates to the repository`() = runBlocking {
        val uri = mockk<android.net.Uri>()
        val viewModel = vm()

        viewModel.importModel(uri)

        awaitVerify { assertEquals(listOf(uri), modelRepo.importedUris) }
    }

    @Test
    fun `Home never gives a recognized image file to the text import repository`() = runBlocking {
        val uri = mockk<android.net.Uri>()
        val image = com.ai.tinymodels.core.imagegen.ImageModelCatalog.entries.first()
        io.mockk.coEvery { imageModels.importIfRecognized(uri, true, any()) } returns
            com.ai.tinymodels.core.imagegen.ImageModel(image, 1L, isImported = true)
        val viewModel = vm()
        viewModel.importModel(uri)
        withTimeout(3_000) { viewModel.importProgress.first { it == null } }
        assertTrue("Home handed a recognized image model to the text importer", modelRepo.importedUris.isEmpty())
        coVerify(exactly = 1) { imageModels.importIfRecognized(uri, true, any()) }
    }

    @Test
    fun `a second import cannot start while Home is copying a model`() = runBlocking {
        val started = Channel<android.net.Uri>(Channel.UNLIMITED)
        val finish = CompletableDeferred<Unit>()
        modelRepo.onImport = { uri, progress ->
            progress(50L, 100L)
            started.send(uri)
            finish.await()
        }
        val uri = mockk<android.net.Uri>()
        val viewModel = vm()
        try {
            viewModel.importModel(uri)
            assertEquals(uri, withTimeout(2_000) { started.receive() })
            assertEquals(50, viewModel.importProgress.value?.percent)

            viewModel.importModel(mockk<android.net.Uri>())

            assertNull("Home started a second copy", withTimeoutOrNull(500) { started.receive() })
        } finally {
            finish.complete(Unit)
        }
        assertNull(withTimeout(2_000) { viewModel.importProgress.first { it == null } })
    }

    @Test
    fun `dashboard reads downloaded files once per refresh`() = runBlocking {
        modelRepo.models.value = listOf(DownloadedModel("m", "m", null, null, "/tmp", 1L))
        modelRepo.files.value = listOf(
            DownloadedModelFile("m", "a.litertlm", FileDownloadStatus.DOWNLOADED, 400L, "/tmp", null)
        )

        awaitDashboard()

        assertEquals(1, modelRepo.fileReads)
    }

    // ---------------------------------------------------------------------
    // Helpers.
    // ---------------------------------------------------------------------

    /** Waits until the fresh-install (no models yet) state is showing. */
    private suspend fun awaitFirstTime(viewModel: HomeViewModel) {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 10_000) {
            if (viewModel.uiState.value is HomeUiState.FirstTime) return
            delay(50)
        }
        error("Timed out waiting for FirstTime, got ${viewModel.uiState.value}")
    }

    /** Polls the fake repo until [model]'s file reaches [expected]. */
    private suspend fun awaitStatus(model: RecommendedModel, expected: FileDownloadStatus) {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < 5_000) {
            if (modelRepo.statusOf(model.modelId, model.fileName) == expected) return
            delay(50)
        }
        error(
            "Timed out waiting for $expected, got " +
                "${modelRepo.statusOf(model.modelId, model.fileName)} " +
                "(updates: ${modelRepo.statusUpdates})"
        )
    }

    /**
     * Re-runs [block] until it stops throwing (for verifications against the
     * download's background dispatcher).
     */
    private suspend fun awaitVerify(block: () -> Unit) {
        val start = System.currentTimeMillis()
        while (true) {
            try {
                block()
                return
            } catch (e: Throwable) {
                if (System.currentTimeMillis() - start > 5_000) throw e
                delay(50)
            }
        }
    }
}

/** ModelRepository fake for Home dashboard tests. */
private class FakeHomeModelRepository : ModelRepository {
    val models = MutableStateFlow<List<DownloadedModel>>(emptyList())
    val files = MutableStateFlow<List<DownloadedModelFile>>(emptyList())
    var lastUsedFile: DownloadedModelFile? = null

    /** Per-model files — [lastUsedFile] stays as the legacy catch-all hook. */
    val fileByModel = mutableMapOf<String, DownloadedModelFile>()

    /** Per-file rows the pause/resume/discard flows read and write. */
    val allFiles = MutableStateFlow<List<DownloadedModelFile>>(emptyList())

    /** Every status write, as "modelId/fileName" to the new status. */
    val statusUpdates = mutableListOf<Pair<String, FileDownloadStatus>>()

    /** URIs passed to [importModel]. */
    val importedUris = mutableListOf<android.net.Uri>()
    var onImport: suspend (android.net.Uri, (Long, Long) -> Unit) -> Unit = { _, _ -> }

    /** How many times the downloaded-files flow has been collected. */
    var fileReads = 0

    /** Inserts (or replaces) a file row so tests can seed a known state. */
    fun seedFile(modelId: String, fileName: String, status: FileDownloadStatus) {
        allFiles.value = allFiles.value.filterNot {
            it.modelId == modelId && it.fileName == fileName
        } + DownloadedModelFile(modelId, fileName, status, 100L, "/tmp", null)
    }

    fun statusOf(modelId: String, fileName: String): FileDownloadStatus? =
        allFiles.value.firstOrNull { it.modelId == modelId && it.fileName == fileName }?.status

    
    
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

    override fun observeDownloadedModels(): Flow<List<DownloadedModel>> = models
    override fun observeDownloadedFiles(): Flow<List<DownloadedModelFile>> =
        files.onStart { fileReads++ }
    override suspend fun getDownloadedModel(modelId: String): DownloadedModel? =
        models.value.singleOrNull { it.modelId == modelId }
    override suspend fun getDownloadedFileForModel(modelId: String): DownloadedModelFile? =
        fileByModel[modelId] ?: lastUsedFile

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
    override suspend fun deleteDownloadedModel(modelId: String) {}
    override fun observeModelFiles(modelId: String): Flow<List<DownloadedModelFile>> = allFiles
    override fun observePausedFiles(): Flow<List<DownloadedModelFile>> = MutableStateFlow(emptyList())
    override fun observeUnfinishedFiles(): Flow<List<DownloadedModelFile>> = allFiles.map { rows ->
        rows.filter { it.status == FileDownloadStatus.PAUSED || it.status == FileDownloadStatus.FAILED }
    }
    override suspend fun getModelFile(modelId: String, fileName: String): DownloadedModelFile? =
        allFiles.value.firstOrNull { it.modelId == modelId && it.fileName == fileName }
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
        allFiles.value = allFiles.value.map {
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
        destinationUri: android.net.Uri
    ): com.ai.tinymodels.core.common.AppResult<android.net.Uri> =
        throw NotImplementedError()
    override suspend fun importModel(
        sourceUri: android.net.Uri,
        onProgress: (bytesCopied: Long, totalBytes: Long) -> Unit
    ): com.ai.tinymodels.core.common.AppResult<DownloadedModel> {
        importedUris += sourceUri
        onImport(sourceUri, onProgress)
        return AppResult.Success(DownloadedModel("imported/model", "imported", null, null, "/tmp", 1L))
    }
}

/** ChatRepository fake with fixed usage stats and a reactive summaries flow. */
private class FakeHomeChatRepository : ChatRepository {
    val summaries = MutableStateFlow(
        listOf(ChatSummary("chat-1", "Hello", "m", "hi", 123L))
    )

    /** Full id returned by [favoriteModelId]. */
    var favoriteModelIdValue: String? = null

    var activityEntries: List<ChatActivityEntry> = emptyList()

    override fun observeChatSummaries(): Flow<List<ChatSummary>> = summaries

    override suspend fun totalChats(): Int = 3
    override suspend fun totalMessages(): Int = 50
    override suspend fun totalTokensGenerated(): Long = 1_000L
    override suspend fun modelsTried(): Int = 2
    override suspend fun chatsSince(sinceMs: Long): Int = 1
    override suspend fun activitySince(sinceMs: Long): List<ChatActivityEntry> =
        activityEntries.filter { it.timestamp >= sinceMs }
    override suspend fun totalCompactions(): Int = 0
    override suspend fun webSearchChats(): Int = 0
    override suspend fun favoriteModelId(): String? = favoriteModelIdValue
    override suspend fun getLastSessionTokensPerSecond(): Float? = 2.5f

    override fun observeMessages(chatId: String) = MutableStateFlow(emptyList<com.ai.tinymodels.domain.model.ChatMessage>())
    override suspend fun getMessages(chatId: String) = emptyList<com.ai.tinymodels.domain.model.ChatMessage>()
    override suspend fun getChat(chatId: String) = null
    override suspend fun createChat(
        modelId: String,
        title: String,
        defaultBackend: com.ai.tinymodels.domain.model.BackendPreference,
        webSearchEnabled: Boolean,
        toolSelection: com.ai.tinymodels.domain.model.ChatToolSelection
    ): com.ai.tinymodels.domain.model.Chat = throw NotImplementedError()
    override suspend fun renameChat(chatId: String, title: String) {}

    override suspend fun setChatPinned(chatId: String, pinned: Boolean) {}
    override suspend fun updateInferenceSettings(
        chatId: String,
        settings: com.ai.tinymodels.domain.model.InferenceSettings
    ) {}
    override suspend fun saveCompaction(chatId: String, summary: String?, cutoffCreatedAt: Long?) {}
    override suspend fun saveMessage(message: com.ai.tinymodels.domain.model.ChatMessage, activityJson: String?) {}
    override suspend fun getReplyActivity(chatId: String): String? = null
    override suspend fun saveReplyActivity(chatId: String, activityJson: String?) {}
    override suspend fun updateWebSearchEnabled(chatId: String, enabled: Boolean) {}
    override suspend fun updateToolSelection(chatId: String, selection: com.ai.tinymodels.domain.model.ChatToolSelection) {}
    override suspend fun editPrompt(
        chatId: String, messageId: String, text: String, confirmedRemovalIds: List<String>?, imagePath: String?
    ) = null
    override suspend fun deleteChat(chatId: String) {}
    override suspend fun clearAllChats() {}
    override suspend fun messageCount(chatId: String): Int = 0
}

/** SettingsRepository fake with a configurable last-used model. */
private class FakeHomeSettingsRepository : com.ai.tinymodels.domain.repository.SettingsRepository {
    private val lastUsedState = MutableStateFlow<String?>(null)
    var lastUsedModelId: String?
        get() = lastUsedState.value
        set(value) { lastUsedState.value = value }
    private val settingsState = MutableStateFlow(com.ai.tinymodels.domain.model.AppSettings())
    var settingsValue
        get() = settingsState.value
        set(value) { settingsState.value = value }

    override suspend fun getLastUsedModelId(): String? = lastUsedModelId

    override fun observeLastUsedModelId(): Flow<String?> = lastUsedState

    override val settings: Flow<com.ai.tinymodels.domain.model.AppSettings> = settingsState
    override val dailyReminders = kotlinx.coroutines.flow.flowOf(com.ai.tinymodels.domain.daily.DailyReminders())
    override suspend fun setReplyLanguage(tag: String) = Unit
    override suspend fun setVoicePreferences(voice: com.ai.tinymodels.domain.voice.VoicePreferences) = Unit
    override suspend fun setTiny(look: com.ai.tinymodels.domain.model.TinyLook) = Unit
    override suspend fun setDigestTime(time: com.ai.tinymodels.domain.daily.DigestTime) = Unit
    override suspend fun setChallengeReminderEnabled(enabled: Boolean) = Unit
    override val huggingFaceToken: Flow<String?> = MutableStateFlow(null)
    override suspend fun getSettings() = settingsValue
    override suspend fun getHuggingFaceToken(): String? = null
    override suspend fun setHuggingFaceToken(token: String?) {}
    override suspend fun setThemeMode(mode: com.ai.tinymodels.domain.model.ThemeMode) {}
    override suspend fun setAppTheme(theme: com.ai.tinymodels.domain.model.AppTheme, useDynamicColor: Boolean) {}
    override suspend fun setDynamicColor(enabled: Boolean) {}
    override suspend fun unlockSpecialWallpaper(wallpaper: com.ai.tinymodels.domain.model.ChatWallpaper) = setChatWallpaper(wallpaper)
    override suspend fun unlockTiny() = Unit
    override suspend fun setChatWallpaper(wallpaper: com.ai.tinymodels.domain.model.ChatWallpaper) {
        settingsValue = settingsValue.copy(chatWallpaper = wallpaper)
    }
    override suspend fun setFontChoice(choice: com.ai.tinymodels.domain.model.FontChoice) {}
    override suspend fun setFontScale(scale: Float) {}
    override suspend fun setServerLimit(minutes: Int?) { settingsValue = settingsValue.copy(serverLimitMinutes = minutes) }
    override suspend fun setDefaultBackend(backend: com.ai.tinymodels.domain.model.BackendPreference) {}
    override suspend fun setWebSearchMode(mode: com.ai.tinymodels.domain.model.WebSearchMode) {
        settingsValue = settingsValue.copy(webSearchEnabled = mode.enabled, webSearchAlways = mode.always)
    }
    override suspend fun setWebSearchEnabled(enabled: Boolean) {}
    override suspend fun setSearchProvider(provider: com.ai.tinymodels.domain.model.SearchProvider) {}
    override suspend fun setSearchApiKey(key: String) {}
    override suspend fun setSearxngUrl(url: String) {}
    override suspend fun setWebReaderFallback(enabled: Boolean) {}
    override suspend fun setWebSearchAlways(enabled: Boolean) {}
    override suspend fun setWifiOnlyDownloads(enabled: Boolean) {}
    override suspend fun setAutoLoadLastModel(enabled: Boolean) {}
    override suspend fun setKeepScreenOn(enabled: Boolean) {}
    override suspend fun setShowTokenCounts(enabled: Boolean) {}
    override suspend fun setThinkingMode(mode: com.ai.tinymodels.domain.model.ThinkingMode) {}
    override suspend fun setShowThinking(enabled: Boolean) {}
    override suspend fun setOnboardingCompleted(completed: Boolean) {}
    override suspend fun setDiscoverDigestEnabled(enabled: Boolean) {}
    override suspend fun setDiscoverFollows(follows: com.ai.tinymodels.domain.model.DiscoverFollows) {}
    override suspend fun setLastUsedModelId(modelId: String) {}
}
