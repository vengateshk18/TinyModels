package com.ai.tinymodels.feature.storage

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import com.ai.tinymodels.R
import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.database.ChatDao
import com.ai.tinymodels.core.database.ModelFileDao
import com.ai.tinymodels.core.database.StorageChatRow
import com.ai.tinymodels.core.database.TinyModelsDatabase
import com.ai.tinymodels.core.database.entities.ModelFileEntity
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.data.discover.DiscoverDigestHistory
import com.ai.tinymodels.data.discover.DiscoverRepository
import com.ai.tinymodels.data.games.GameSessionDao
import com.ai.tinymodels.data.games.GamesDatabase
import com.ai.tinymodels.data.imagegen.ImageUsage
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.data.repository.ModelRepositoryImpl
import com.ai.tinymodels.data.repository.SettingsRepositoryImpl
import com.ai.tinymodels.domain.model.AppSettings
import com.ai.tinymodels.domain.model.DiscoverFollows
import com.ai.tinymodels.domain.usecase.model.ActiveDownload
import com.ai.tinymodels.domain.usecase.model.DownloadModelUseCase
import com.ai.tinymodels.domain.usecase.model.DownloadStatus
import com.ai.tinymodels.feature.discover.ArticleReadingPositions
import com.ai.tinymodels.feature.discover.PaperReadingPositions
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class StorageViewModelTest {
    @get:Rule val files = TemporaryFolder()
    private val context = mockk<Context>()
    private val models = mockk<ModelFileDao>(relaxUnitFun = true)
    private val chats = mockk<ChatDao>(relaxUnitFun = true)
    private val games = mockk<GameSessionDao>(relaxUnitFun = true)
    private val downloads = mockk<DownloadModelUseCase>()
    private val engine = mockk<ModelManager>()
    private val settings = mockk<SettingsRepositoryImpl>(relaxUnitFun = true)
    private val discover = mockk<DiscoverRepository>()
    private val digest = mockk<DiscoverDigestHistory>(relaxUnitFun = true)
    private val challenge = mockk<com.ai.tinymodels.data.daily.DailyChallengeStore>(relaxUnitFun = true)
    private val articles = mockk<ArticleReadingPositions>(relaxUnitFun = true)
    private val papers = mockk<PaperReadingPositions>(relaxUnitFun = true)
    private val images = mockk<GeneratedImageRepository>(relaxUnitFun = true)
    private val imageModels = mockk<ImageModelRepository>(relaxUnitFun = true)
    private val documents = mockk<com.ai.tinymodels.data.documents.DocumentLibrary>(relaxUnitFun = true)
    private val addOns = mockk<com.ai.tinymodels.data.addons.AddOnStore>(relaxUnitFun = true)
    private val data = StorageData(
        context, models, chats, games, engine, downloads, settings, discover, digest, challenge, articles, papers, images, imageModels, documents, addOns
    )
    private val cache get() = files.root.resolve("cache")
    private fun file(name: String, bytes: Int = 1) = files.root.resolve(name).apply {
        parentFile!!.mkdirs()
        writeBytes(ByteArray(bytes))
    }

    @Before fun setup() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        cache.mkdirs()
        every { context.filesDir } returns files.root
        every { context.cacheDir } returns cache
        every { context.getDatabasePath(any()) } answers { files.root.resolve(firstArg<String>()) }
        every { context.getString(any()) } answers { firstArg<Int>().toString() }
        every { downloads.observeActiveDownloads() } returns flowOf(emptyList())
        coEvery { models.getAll() } returns emptyList()
        coEvery { games.count() } returns 0
        coEvery { documents.count() } returns 0
        every { addOns.bytesUsed() } returns 0L
        coEvery { imageModels.bytesUsed() } returns 0L
        coEvery { images.usage() } returns ImageUsage(0L, 0, 0L)
        coEvery { chats.storageChats() } returns emptyList()
        coEvery { chats.imagePaths(any()) } returns emptyList()
        coEvery { chats.totalTokensGenerated() } returns 0L
        coEvery { settings.getSettings() } returns AppSettings()
        every { engine.isAppServerReserved } returns false
        coEvery { engine.withStorageAccess(any(), any()) } coAnswers {
            secondArg<suspend () -> Unit>().invoke()
            true
        }
        coEvery { discover.clearCache(any()) } answers { firstArg<(File) -> Unit>()(cache.resolve("discover")) }
        every { articles.count() } returns 0
        every { papers.count() } returns 0
    }

    @After fun teardown() = Dispatchers.resetMain()

    private suspend fun ready() = StorageViewModel(context, data).also { it.success() }

    private suspend fun StorageViewModel.success(message: Int? = null) = withTimeout(5_000) {
        state.filterIsInstance<StorageUiState.Success>().first {
            !it.refreshing && it.actionInProgress == null && it.message == message?.toString()
        }
    }

    @Test fun documentsAndOptionalDownloadsAreMeasuredAndRemovedOnTheirOwn() = runBlocking {
        file(com.ai.tinymodels.data.documents.DocumentsDatabase.NAME, 70)
        file(com.ai.tinymodels.data.documents.DocumentsDatabase.NAME + "-wal", 5)
        coEvery { documents.count() } returns 3
        every { addOns.bytesUsed() } returns 900L
        val vm = ready()
        val found = vm.success().breakdown
        assertEquals(75L, found.documentBytes)
        assertEquals(3, found.documentCount)
        assertEquals(900L, found.addOnBytes)
        vm.clearDocuments(); vm.success(R.string.storage_action_done)
        coVerify(exactly = 1) { documents.deleteAll() }
        coVerify(exactly = 0) { addOns.remove(any()) }
        vm.consumeMessage()
        vm.clearAddOns(); vm.success(R.string.storage_action_done)
        com.ai.tinymodels.data.addons.AddOn.entries.forEach { coVerify(exactly = 1) { addOns.remove(it) } }
    }

    @Test fun resettingTheAppAlsoRemovesDocumentsAndDownloads() = runBlocking {
        val vm = ready()
        vm.resetAppData(); vm.success(R.string.storage_action_done)
        coVerify { documents.deleteAll() }
        com.ai.tinymodels.data.addons.AddOn.entries.forEach { coVerify { addOns.remove(it) } }
    }

    @Test fun scanCountsSharedDatabaseOnlyOnceAndSeparatesReaderData() = runBlocking {
        file(TinyModelsDatabase.NAME, 100)
        file(TinyModelsDatabase.NAME + "-wal", 20)
        file(GamesDatabase.NAME, 90)
        file(GamesDatabase.NAME + "-shm", 10)
        file("cache/discover/blog", 30)
        file("cache/paper-pdfs/001.pdf", 40)
        file("cache/paper-pdf-shares/001.pdf", 40)
        file("cache/paper-pdfs/002.pdf.new", 10)
        file("chat_images/1.jpg", 15)
        file("models/org_model/weights.part", 5)
        coEvery { chats.storageChats() } returns listOf(StorageChatRow("a", " ", 2), StorageChatRow("b", "Two", 1))
        coEvery { games.count() } returns 7
        every { articles.count() } returns 1
        every { papers.count() } returns 2
        coEvery { settings.getSettings() } returns AppSettings(
            discoverDigestEnabled = true,
            discoverFollows = DiscoverFollows(setOf("ai"), setOf("adam", "eve"))
        )

        val result = ready().success().breakdown
        assertEquals(310L, result.totalTrackedBytes)
        assertEquals(135L, result.chatStorageBytes)
        assertEquals(3, result.messageCount)
        assertEquals(R.string.storage_untitled_chat.toString(), result.chatItems.first().title)
        assertEquals(7, result.gameCount)
        assertEquals(3, result.readingPositionCount)
        assertEquals(3, result.discoverFollowCount)
        assertTrue(result.discoverDigestEnabled)
        assertEquals(1, result.paperPdfCount)
    }

    @Test fun resetStopsDiscoverDigestBeforeClearingFollowedInterests() = runBlocking {
        val db = file(TinyModelsDatabase.NAME)
        val gameDb = file(GamesDatabase.NAME)
        val lock = file("tn_security/lock")
        val model = file("models/model/model.gguf")
        val chat = file("chat_images/1.jpg")
        val pdf = file("cache/paper-pdfs/123.pdf")
        val vm = ready()
        vm.resetAppData()
        vm.success(R.string.storage_action_done)
        coVerifyOrder {
            settings.setDiscoverDigestEnabled(false)
            settings.setDiscoverFollows(DiscoverFollows())
            digest.clearHistory()
            chats.removeAllWithMessages()
            games.clearAll()
            settings.resetPreferences()
        }
        assertTrue(listOf(db, gameDb, lock).all(File::exists))
        assertTrue(listOf(model, chat, pdf).none(File::exists))
    }

    @Test fun activeDownloadsBlockDiscardAndEntireResetBeforeAnyMutation() = runBlocking {
        val part = file("models/org_model/model.gguf.part")
        every { downloads.observeActiveDownloads() } returns flowOf(
            listOf(ActiveDownload(modelId = "org/model", fileName = null, status = DownloadStatus.DOWNLOADING))
        )
        val vm = ready()
        val item = vm.success().breakdown.partialDownloadItems.single()
        assertTrue(item.active)
        vm.deletePartialDownload(item)
        vm.success(R.string.storage_download_active)
        vm.consumeMessage()
        vm.resetAppData()
        vm.success(R.string.storage_download_active)
        assertTrue(part.exists())
        coVerify(exactly = 0) {
            engine.withStorageAccess(any(), any())
            settings.setDiscoverDigestEnabled(any())
            games.clearAll()
        }
    }

    @Test fun importCannotBeDeletedWhileTheFileIsWaitingForItsRoomRow() = runBlocking {
        val uri = mockk<Uri>()
        val cursor = mockk<Cursor>(relaxed = true) {
            every { moveToFirst() } returns true
            every { getColumnIndexOrThrow(any()) } returns 0
            every { getString(0) } returns "sample.gguf"
        }
        val resolver = mockk<ContentResolver>(relaxed = true) {
            every { query(any(), any(), any(), any(), any()) } returns cursor
            every { openInputStream(uri) } returns byteArrayOf(1, 2, 3).inputStream()
        }
        every { context.contentResolver } returns resolver
        coEvery { models.getByModelId("sample") } returns emptyList()
        val io = mockk<DispatcherProvider> { every { io } returns Dispatchers.IO }
        val repo = ModelRepositoryImpl(context, mockk(relaxed = true), models, mockk(), io)
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        coEvery { models.insert(any()) } coAnswers {
            started.complete(Unit) // after publication, before the Room row is visible
            check(release.await(10, TimeUnit.SECONDS))
        }
        val import = async(Dispatchers.IO) { repo.importModel(uri) }
        try {
            withTimeout(5_000) { started.await() }
            val vm = ready()
            val file = files.root.resolve("models/sample/sample.gguf")
            assertTrue(file.exists())
            vm.deleteOrphanFile(file.path)
            val result = withTimeout(5_000) { vm.state.filterIsInstance<StorageUiState.Success>().first { it.message != null } }
            assertEquals(R.string.storage_download_active.toString(), result.message)
            assertTrue(file.exists())
        } finally {
            release.countDown()
        }
        assertTrue(import.await() is AppResult.Success)
    }

    @Test fun modelInUseBlocksResetBeforeTouchingUserData() = runBlocking {
        coEvery { engine.withStorageAccess(any(), any()) } returns false
        val photo = file("chat_images/1.jpg")
        val vm = ready()
        vm.resetAppData()
        vm.success(R.string.storage_model_busy)
        assertTrue(photo.exists())
        coVerify(exactly = 0) { models.clearStorage() }
    }

    @Test fun staleModelDeletionDoesNotDeleteSiblingsOrClaimSuccess() = runBlocking {
        val model = file("models/org_model/model.gguf")
        val other = file("models/org_model/projector.gguf")
        val row = ModelFileEntity("org/model", model.name, "DOWNLOADED", 1, model.parent, null)
        coEvery { models.getAll() } returns listOf(row)
        coEvery { models.getByModelIdAndFile(row.modelId, row.fileName) } returns row
        val vm = ready()
        check(model.delete())
        check(model.mkdir())
        vm.deleteDownloadedModelFile(row.modelId, row.fileName)
        vm.success(R.string.storage_action_failed)
        assertTrue(other.exists())
        coVerify(exactly = 0) { models.removeDownloadedFile(any(), any()) }
    }

    @Test fun deletingOneChatPreservesForkPhotosAndFilesOutsideThePhotoDirectory() = runBlocking {
        val shared = file("chat_images/shared.jpg")
        val own = file("chat_images/own.jpg")
        val external = file("private/keep.jpg")
        coEvery { chats.imagePaths("fork") } returns listOf(shared.path, own.path, external.path)
        coEvery { chats.imagePaths(null) } returns listOf(shared.path)
        val vm = ready()
        vm.deleteChat("fork")
        vm.success(R.string.storage_action_done)
        assertTrue(shared.exists())
        assertTrue(external.exists())
        assertFalse(own.exists())
    }

    @Test fun clearingImagesDetachesFilesWithoutDeletingChats() = runBlocking {
        val image = file("chat_images/1.jpg")
        val vm = ready()
        vm.clearChatImages()
        vm.success(R.string.storage_action_done)
        assertFalse(image.exists())
        coVerify { chats.detachImages() }
        coVerify(exactly = 0) { chats.removeAllWithMessages() }
    }

    @Test fun discoverDeletionsAreIndependentAndNeverRemoveLiveShares() = runBlocking {
        val cacheFile = file("cache/discover/article")
        val pdf = file("cache/paper-pdfs/1.pdf")
        val share = file("cache/paper-pdf-shares/1.pdf")
        val vm = ready()
        vm.clearDiscoverCache()
        vm.success(R.string.storage_action_done)
        assertFalse(cacheFile.exists())
        assertTrue(pdf.exists())
        coVerify(exactly = 0) { settings.setDiscoverDigestEnabled(any()) }
        vm.consumeMessage()
        vm.clearPaperPdfs()
        vm.success(R.string.storage_action_done)
        assertFalse(pdf.exists())
        assertTrue(share.exists())
        verify(exactly = 0) { articles.clearPositions(); papers.clearPositions() }
        vm.consumeMessage()
        vm.clearReadingPositions()
        vm.success(R.string.storage_action_done)
        verify { articles.clearPositions(); papers.clearPositions() }
    }

    @Test fun mediaCleanupOnlyRemovesExpiredCameraAndVoiceFiles() = runBlocking {
        val old = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(2)
        val voice = file("cache/voice_tts_1.wav").apply { setLastModified(old) }
        val camera = file("cache/camera_images/camera_1.jpg").apply { setLastModified(old) }
        val recent = file("cache/voice_tts_2.wav")
        val sdk = file("cache/sdk.bin").apply { setLastModified(old) }
        val vm = ready()
        assertEquals(2L, vm.success().breakdown.appCacheBytes)
        vm.clearAppCache()
        vm.success(R.string.storage_action_done)
        assertTrue(recent.exists() && sdk.exists())
        assertFalse(voice.exists() || camera.exists())
    }

    @Test fun refreshAndDuplicateDeletesCannotRaceInFlightGameDeletion() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        coEvery { games.count() } returns 3
        coEvery { games.clearAll() } coAnswers { entered.complete(Unit); release.await() }
        val vm = ready()
        vm.clearGames()
        withTimeout(5_000) { entered.await() }
        vm.refresh()
        vm.clearGames()
        vm.clearChats()
        coEvery { games.count() } returns 0
        release.complete(Unit)
        assertEquals(0, vm.success(R.string.storage_action_done).breakdown.gameCount)
        coVerify(exactly = 1) { games.clearAll() }
        coVerify(exactly = 0) { chats.removeAllWithMessages() }
    }

    @Test fun failedActionAndFailedRescanKeepTheSnapshotAndReportTheActionError() = runBlocking {
        coEvery { games.count() } returns 2
        val vm = ready()
        coEvery { games.clearAll() } throws IOException("private path")
        coEvery { games.count() } throws IOException("another private path")
        vm.clearGames()
        val result = withTimeout(5_000) { vm.state.filterIsInstance<StorageUiState.Success>().first { it.message != null } }
        assertEquals(2, result.breakdown.gameCount)
        assertTrue(result.message!!.contains(R.string.storage_action_failed.toString()))
    }

    @Test fun galleryAndModelDeletionAreSeparateWhileResetCoversBoth() = runBlocking {
        coEvery { imageModels.bytesUsed() } returns 100L
        coEvery { images.usage() } returns ImageUsage(30L, 2, 10L)
        val vm = ready()
        val before = vm.success().breakdown
        assertEquals(140L, before.totalTrackedBytes)
        assertEquals(2, before.generatedImageCount)
        vm.clearGeneratedImages()
        vm.success(R.string.storage_action_done)
        coVerify(exactly = 1) { images.deleteAll() }
        coVerify(exactly = 0) { imageModels.clearAll(); chats.removeAllWithMessages() }
        vm.consumeMessage()
        vm.clearImageModels()
        vm.success(R.string.storage_action_done)
        coVerify(exactly = 1) { imageModels.clearAll() }
        vm.consumeMessage()
        vm.resetAppData()
        vm.success(R.string.storage_action_done)
        coVerify(exactly = 2) { images.deleteAll(); imageModels.clearAll() }
        coVerify { images.clearBenchmarks() }
    }

    @Test fun busyImageRuntimeRejectsResetBeforeDeletingTextModelsOrGallery() = runBlocking {
        val model = file("models/org_model/weights.gguf")
        coEvery { imageModels.clearAll() } throws com.ai.tinymodels.data.imagegen.ImageModelTransferException(
            com.ai.tinymodels.data.imagegen.ImageModelTransferIssue.BUSY
        )
        val vm = ready()
        vm.resetAppData()
        vm.success(R.string.storage_model_busy)
        assertTrue(model.exists())
        coVerify(exactly = 0) {
            models.clearStorage()
            images.deleteAll()
            chats.removeAllWithMessages()
        }
    }
}
