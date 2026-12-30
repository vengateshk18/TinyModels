package com.ai.tinymodels.core.inference

import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.common.fakeStringContext
import com.ai.tinymodels.core.imagegen.ImageRuntimeReservation
import com.ai.tinymodels.core.inference.runtime.ChatStreamChunk
import com.ai.tinymodels.core.inference.runtime.ChatSession
import com.ai.tinymodels.core.inference.runtime.ModelRuntime
import com.ai.tinymodels.core.inference.runtime.RuntimeInitRequest
import com.ai.tinymodels.core.inference.runtime.RuntimeRegistry
import com.ai.tinymodels.core.inference.runtime.SessionRequest
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.ModelFormat
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModelManagerImageReservationTest {
    @get:Rule val files = TemporaryFolder()

    @Before
    fun configureMemorySnapshot() {
        mockkObject(MemoryUtils)
        every { MemoryUtils.snapshot(any()) } returns MemoryUtils.MemorySnapshot(
            availableBytes = 4_000_000_000,
            totalBytes = 8_000_000_000,
            lowMemory = false,
            thresholdBytes = 200_000_000,
        )
    }

    @After
    fun restoreMemorySnapshot() {
        unmockkObject(MemoryUtils)
    }

    @Test
    fun imageOwnerBlocksModelLoadingSessionAccessServerAndStorage() = runTest {
        val gguf = TestRuntime(ModelFormat.GGUF)
        val manager = manager(gguf)
        val images = images(manager)
        val owner = Any()
        val model = files.newFile("weights.gguf")
        assertTrue(images.tryAcquire(owner))

        assertTrue(load(manager, model) is AppResult.Error)
        assertEquals(0, gguf.initializations)
        assertTrue(manager.engineState.value is ModelManager.EngineState.Idle)
        assertFalse(manager.reserveForAppServer(Any()))
        assertTrue(runCatching { manager.createSession(SessionRequest(128)) }.exceptionOrNull() is InferenceException)
        assertTrue(runCatching {
            manager.withSession(SessionRequest(128)) { error("must not run") }
        }.exceptionOrNull() is InferenceException)
        assertFalse(manager.withStorageAccess(null) { error("must not delete") })
        manager.unloadModel()
        assertFalse(manager.reloadWithoutVision())

        assertFalse(images.tryAcquire(Any()))
        images.release(owner)
        assertTrue(load(manager, model) is AppResult.Success)
    }

    @Test
    fun benchmarkAndServerCannotBothReserveAndHostedFilesAreProtectedDuringATurn() = runTest {
        val runtime = TestRuntime(ModelFormat.GGUF).apply { sessionFactory = { mockk(relaxed = true) } }
        val manager = manager(runtime)
        val owner = Any()
        val benchmark = Job()
        assertTrue(manager.retainBenchmarkWork(benchmark))
        assertFalse(manager.reserveForAppServer(owner))
        assertFalse(manager.withStorageAccess(null) { error("must not delete during benchmark") })
        benchmark.complete()
        assertTrue(manager.reserveForAppServer(owner))
        val secondBenchmark = Job()
        assertFalse(manager.retainBenchmarkWork(secondBenchmark))
        secondBenchmark.complete()
        val file = files.newFile("shared.gguf").apply { writeText("fixture") }
        assertTrue(manager.loadForAppServer("shared", file, owner) is AppResult.Success)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val turn = launch {
            manager.withAppServerSession(SessionRequest(2048), file, owner) {
                entered.complete(Unit)
                release.await()
            }
        }
        entered.await()
        assertTrue(manager.isAppServerReserved)
        assertFalse(manager.withStorageAccess("shared") { file.writeText("replacement") })
        assertFalse(manager.withStorageAccess("shared") { file.delete() })
        assertEquals("fixture", file.readText())
        release.complete(Unit)
        turn.join()
        manager.releaseAppServer(owner)
        assertTrue(manager.withStorageAccess("shared") { check(file.delete()) })
    }

    @Test
    fun onlyTheCurrentImageOwnerCanReleaseTheReservation() = runTest {
        val images = images(manager())
        // Structurally equal tokens are deliberately not interchangeable.
        val first: Any = String(charArrayOf('a'))
        val second: Any = String(charArrayOf('a'))
        assertEquals(first, second)
        assertTrue(images.tryAcquire(first))
        assertFalse(images.tryAcquire(first))
        images.release(second)
        assertFalse(images.tryAcquire(second))
        images.release(first)
        assertTrue(images.tryAcquire(second))
        images.release(first)
        assertFalse(images.tryAcquire(Any()))
        images.release(second)
        assertTrue(images.tryAcquire(Any()))
    }

    @Test
    fun appServerReservationBlocksImageEvenBeforeTheServerModelIsLoaded() = runTest {
        val manager = manager()
        val server = Any()
        val images = images(manager)
        assertTrue(manager.reserveForAppServer(server))
        assertFalse(images.tryAcquire(Any()))
        manager.releaseAppServer(Any())
        assertFalse(images.tryAcquire(Any()))
        manager.releaseAppServer(server)
        assertTrue(images.tryAcquire(Any()))
    }

    @Test
    fun theServerCanLendItsEngineToOnePictureAndTakesItBack() = runTest {
        val gguf = TestRuntime(ModelFormat.GGUF)
        val manager = manager(gguf)
        val server = Any()
        val images = images(manager)
        val picture = Any()
        val weights = files.newFile("weights.gguf")
        assertTrue(manager.reserveForAppServer(server))
        assertTrue(manager.loadForAppServer("m", weights, server) is AppResult.Success)
        assertFalse("only its owner can lend it", manager.lendServerEngine(Any()))
        assertTrue(manager.lendServerEngine(server))
        assertFalse("two models never share the memory", gguf.isInitialized)
        assertTrue(images.tryAcquire(picture))
        assertFalse(images.tryAcquire(Any()))
        images.release(picture)
        manager.takeServerEngineBack(server)
        assertFalse(images.tryAcquire(Any()))
        assertTrue(manager.loadForAppServer("m", weights, server) is AppResult.Success)
    }

    @Test
    fun imageCannotEvictResidentTextRuntimeEvenWhenUiEngineStateIsError() = runTest {
        val gguf = TestRuntime(ModelFormat.GGUF)
        val manager = manager(gguf)
        assertTrue(load(manager, files.newFile("weights.gguf")) is AppResult.Success)
        assertTrue(load(manager, File(files.root, "missing.gguf")) is AppResult.Error)
        assertTrue(manager.engineState.value is ModelManager.EngineState.Error)
        assertFalse(images(manager).tryAcquire(Any()))
        assertTrue(gguf.isInitialized)
        assertEquals(0, gguf.closes)
        manager.unloadModel()
        assertTrue(images(manager).tryAcquire(Any()))
    }

    @Test
    fun storageOperationInProgressRejectsImageAdmissionWithoutQueuing() = runTest {
        val manager = manager()
        val entered = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val cleanup = launch {
            assertTrue(manager.withStorageAccess(null) {
                entered.complete(Unit)
                finish.await()
            })
        }
        entered.await()
        try {
            assertFalse(images(manager).tryAcquire(Any()))
        } finally {
            finish.complete(Unit)
        }
        cleanup.join()
        assertTrue(images(manager).tryAcquire(Any()))
    }

    @Test
    fun cancellingInitialLoadDrainsNativeCloseBeforeImageAdmission() = runTest {
        val gguf = TestRuntime(ModelFormat.GGUF)
        val entered = CompletableDeferred<Unit>()
        val blockedLoad = CompletableDeferred<Unit>()
        val closeEntered = CompletableDeferred<Unit>()
        val finishClose = CompletableDeferred<Unit>()
        gguf.afterAllocate = { entered.complete(Unit); blockedLoad.await() }
        gguf.beforeFree = { closeEntered.complete(Unit); finishClose.await() }
        val manager = manager(gguf)
        val model = files.newFile("weights.gguf")
        val opening = launch { load(manager, model) }
        entered.await()
        try {
            opening.cancel()
            testScheduler.runCurrent()
            assertTrue("partially loaded handle must be closing", closeEntered.isCompleted)
            assertFalse(images(manager).tryAcquire(Any()))
        } finally {
            finishClose.complete(Unit)
        }
        opening.join()
        assertFalse(gguf.isInitialized)
        assertEquals(1, gguf.closes)
        assertTrue(manager.engineState.value is ModelManager.EngineState.Idle)
        assertTrue(images(manager).tryAcquire(Any()))
    }

    @Test
    fun cancellingDifferentTextFormatPreservesThePreviousResidentModel() = runTest {
        val litert = TestRuntime(ModelFormat.LITERTLM)
        val gguf = TestRuntime(ModelFormat.GGUF)
        val manager = manager(litert, gguf)
        val previous = files.newFile("previous.litertlm")
        assertTrue(load(manager, previous) is AppResult.Success)
        val entered = CompletableDeferred<Unit>()
        val blockedLoad = CompletableDeferred<Unit>()
        gguf.afterAllocate = { entered.complete(Unit); blockedLoad.await() }
        val next = files.newFile("next.gguf")
        val opening = launch { load(manager, next) }
        entered.await()
        opening.cancel()
        opening.join()

        assertFalse(gguf.isInitialized)
        assertEquals(1, gguf.closes)
        assertEquals(0, litert.closes)
        assertTrue(manager.hasLoadedFile(previous))
    }

    @Test
    fun idleCachedTextModelIsOnlyClosedOnConfirmedRelease() = runTest {
        val gguf = TestRuntime(ModelFormat.GGUF)
        val manager = manager(gguf)
        val model = files.newFile("weights.gguf")
        assertTrue(load(manager, model) is AppResult.Success)

        assertEquals(ImageRuntimeAccess.CACHED_TEXT_MODEL, manager.imageRuntimeAccess())
        assertFalse(images(manager).tryAcquire(Any()))
        assertEquals(0, gguf.closes)

        assertTrue(manager.releaseIdleTextModelForImages())
        assertEquals(1, gguf.closes)
        assertTrue(images(manager).tryAcquire(Any()))
    }

    @Test
    fun gameOrBenchmarkStillFinishingKeepsCachedTextModelUntilItsJobCompletes() = runTest {
        val gguf = TestRuntime(ModelFormat.GGUF)
        val manager = manager(gguf)
        val model = files.newFile("weights.gguf")
        val doingWork = CompletableDeferred<Unit>()
        val drain = CompletableDeferred<Unit>()
        val work = launch {
            manager.retainTextWork(coroutineContext[Job]!!)
            assertTrue(load(manager, model) is AppResult.Success)
            try {
                doingWork.complete(Unit)
                CompletableDeferred<Unit>().await()
            } finally {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { drain.await() }
            }
        }
        doingWork.await()
        work.cancel()
        try {
            assertEquals(ImageRuntimeAccess.BUSY, manager.imageRuntimeAccess())
            assertFalse(manager.releaseIdleTextModelForImages())
            assertEquals(0, gguf.closes)
        } finally {
            drain.complete(Unit)
        }
        work.join()
        assertTrue(manager.releaseIdleTextModelForImages())
    }

    @Test
    fun gameModelIsReleasedOnceTheGameScreenCloses() = runTest {
        val gguf = TestRuntime(ModelFormat.GGUF)
        val manager = manager(gguf)
        val game = Job()
        manager.retainTextWork(game)
        assertTrue(load(manager, files.newFile("weights.gguf")) is AppResult.Success)
        testScheduler.runCurrent()
        assertEquals(0, gguf.closes)

        game.cancel()
        testScheduler.advanceUntilIdle()

        assertEquals(1, gguf.closes)
        assertFalse(manager.isModelLoaded)
        assertEquals(ImageRuntimeAccess.AVAILABLE, manager.imageRuntimeAccess())
    }

    @Test
    fun benchmarkModelIsReleasedWhenTheRunEnds() = runTest {
        val gguf = TestRuntime(ModelFormat.GGUF)
        val manager = manager(gguf)
        val run = Job()
        assertTrue(manager.retainBenchmarkWork(run))
        assertTrue(load(manager, files.newFile("weights.gguf")) is AppResult.Success)

        run.complete()
        testScheduler.advanceUntilIdle()

        assertEquals(1, gguf.closes)
        assertFalse(manager.isModelLoaded)
    }

    @Test
    fun finishedGameKeepsAModelThatAnotherGameOrAChatStillUses() = runTest {
        val gguf = TestRuntime(ModelFormat.GGUF)
        val manager = manager(gguf)
        val model = files.newFile("weights.gguf")
        val first = Job()
        val second = Job()
        manager.retainTextWork(first)
        manager.retainTextWork(second)
        assertTrue(load(manager, model) is AppResult.Success)

        first.cancel()
        testScheduler.advanceUntilIdle()
        assertEquals(0, gguf.closes)

        val chat = Any()
        assertTrue(manager.loadModel(model.name, model, BackendPreference.CPU, cacheDir = files.root, chatOwner = chat)
            is AppResult.Success)
        second.cancel()
        testScheduler.advanceUntilIdle()
        assertEquals(0, gguf.closes)
        assertTrue(manager.isModelLoaded)

        manager.unloadInBackground(chat)
        testScheduler.advanceUntilIdle()
        assertEquals(1, gguf.closes)
    }

    @Test
    fun chatHandoffAndDelayedCleanupCannotCloseAnotherChatWithTheSameModel() = runTest {
        val gguf = TestRuntime(ModelFormat.GGUF)
        val manager = manager(gguf)
        val model = files.newFile("weights.gguf")
        val oldChat = Any()
        val currentChat = Any()
        assertTrue(manager.loadModel(model.name, model, BackendPreference.CPU, chatOwner = currentChat)
            is AppResult.Success)
        assertFalse(manager.releaseIdleTextModelForImages())
        assertFalse(manager.releaseChatForImages(oldChat) { _, _ -> error("wrong chat") })
        manager.unloadInBackground(oldChat)
        testScheduler.runCurrent()
        assertEquals(0, gguf.closes)

        var releasedId: String? = null
        assertTrue(manager.releaseChatForImages(currentChat) { id, _ -> releasedId = id })
        assertEquals(model.name, releasedId)
        assertEquals(1, gguf.closes)
    }

    @Test
    fun confirmedRecoveryCannotReleaseServerOrAnImageReservation() = runTest {
        val manager = manager()
        val server = Any()
        assertTrue(manager.reserveForAppServer(server))
        assertEquals(ImageRuntimeAccess.SERVER, manager.imageRuntimeAccess())
        assertFalse(manager.releaseIdleTextModelForImages())
        manager.releaseAppServer(server)

        assertTrue(images(manager).tryAcquire(Any()))
        assertEquals(ImageRuntimeAccess.BUSY, manager.imageRuntimeAccess())
        assertFalse(manager.releaseIdleTextModelForImages())
    }

    @Test
    fun chatCanReuseOnlyTheExactFileHostedByAppServer() = runTest {
        val runtime = TestRuntime(ModelFormat.GGUF)
        val manager = manager(runtime)
        val shared = files.newFile("shared.gguf")
        val other = files.newFile("other.gguf")
        val server = Any()
        val chat = Any()
        assertTrue(manager.reserveForAppServer(server))
        assertTrue(manager.loadForAppServer("api-id", shared, server) is AppResult.Success)

        assertTrue(manager.loadModel("local-id", shared, BackendPreference.CPU, chatOwner = chat) is AppResult.Error)
        kotlinx.coroutines.withContext(ServerLocalPermit(server)) {
            assertTrue(manager.loadModel("local-id", shared, BackendPreference.CPU, chatOwner = chat) is AppResult.Success)
        }
        assertTrue(manager.loadModel("local-id", other, BackendPreference.CPU, chatOwner = chat) is AppResult.Error)
        assertEquals(1, runtime.initializations)
    }

    @Test
    fun leavingTheBorrowingRoomKeepsTheHostedModelLoaded() = runTest {
        val runtime = TestRuntime(ModelFormat.GGUF)
        val manager = manager(runtime)
        val shared = files.newFile("hosted.gguf")
        val server = Any()
        val chat = Any()
        assertTrue(manager.reserveForAppServer(server))
        assertTrue(manager.loadForAppServer("api", shared, server) is AppResult.Success)
        kotlinx.coroutines.withContext(ServerLocalPermit(server)) {
            assertTrue(manager.loadModel("local", shared, BackendPreference.CPU, chatOwner = chat) is AppResult.Success)
        }

        manager.unloadInBackground(chat)
        testScheduler.runCurrent()

        assertTrue(manager.hasLoadedFile(shared))
        assertEquals(0, runtime.closes)
        assertTrue(runCatching { manager.createSession(SessionRequest(2048), owner = chat) }.isFailure)
    }

    @Test
    fun localAndApiTurnsWaitForEachOtherAndUseSeparateSessions() = runTest {
        val runtime = TestRuntime(ModelFormat.GGUF)
        val manager = manager(runtime)
        val shared = files.newFile("shared.gguf")
        val server = Any()
        val chat = Any()
        val finishApi = CompletableDeferred<Unit>()
        val finishLocal = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        runtime.sessionFactory = { request ->
            val local = request.systemInstruction == "local"
            mockk<ChatSession>(relaxed = true).also { session ->
                every { session.inputBudget } returns null
                every { session.send(any(), any()) } returns flow {
                    events += if (local) "local" else "api"
                    if (local) finishLocal.await() else finishApi.await()
                    emit(ChatStreamChunk.EMPTY.copy(answer = if (local) "private" else "remote"))
                }
            }
        }
        assertTrue(manager.reserveForAppServer(server))
        assertTrue(manager.loadForAppServer("api", shared, server) is AppResult.Success)
        kotlinx.coroutines.withContext(ServerLocalPermit(server)) {
            assertTrue(manager.loadModel("local", shared, BackendPreference.CPU, chatOwner = chat) is AppResult.Success)
        }
        val local = kotlinx.coroutines.withContext(ServerLocalPermit(server)) {
            manager.createSession(SessionRequest(2048, systemInstruction = "local"), owner = chat)
        }

        val first = launch { manager.withAppServerSession(SessionRequest(2048), shared, server) {
            assertEquals("remote", it.send("public").toList().single().answer)
        } }
        testScheduler.runCurrent()
        assertTrue(runCatching { local.send("without admission").toList() }.isFailure)
        val queued = launch(ServerLocalPermit(server)) {
            assertEquals("private", local.send("private question").toList().single().answer)
        }
        testScheduler.runCurrent()
        assertEquals(listOf("api"), events)
        finishApi.complete(Unit)
        testScheduler.runCurrent()
        assertEquals(listOf("api", "local"), events)
        val second = launch { manager.withAppServerSession(SessionRequest(2048), shared, server) {
            it.send("public again").toList()
        } }
        testScheduler.runCurrent()
        assertEquals(listOf("api", "local"), events)
        finishLocal.complete(Unit)
        first.join()
        queued.join()
        second.join()
        assertEquals(listOf("api", "local", "api"), events)
    }

    @Test
    fun serverSwitchFreesPreviousWeightsBeforeOpeningTheNextFormat() = runTest {
        val one = TestRuntime(ModelFormat.GGUF)
        val two = TestRuntime(ModelFormat.LITERTLM)
        val manager = manager(one, two)
        val owner = Any()
        assertTrue(manager.reserveForAppServer(owner))
        assertTrue(manager.loadForAppServer("one", files.newFile("one.gguf"), owner) is AppResult.Success)
        var overlapped = false
        two.afterAllocate = { overlapped = one.isInitialized }
        assertTrue(manager.loadForAppServer("two", files.newFile("two.litertlm"), owner) is AppResult.Success)
        assertFalse("Two model weights must never overlap on a server switch", overlapped)
        assertEquals(1, one.closes)
    }

    @Test
    fun delayedGgufCloseBlocksStudioBenchmarkServerAndStorageUntilWeightsAreFree() = runTest {
        val gguf = TestRuntime(ModelFormat.GGUF)
        val litert = TestRuntime(ModelFormat.LITERTLM)
        val manager = manager(gguf, litert)
        val weights = files.newFile("mapped.gguf").apply { writeText("weights") }
        val other = files.newFile("next.litertlm")
        assertTrue(load(manager, weights) is AppResult.Success)
        gguf.deferFree = true
        assertFalse(manager.withStorageAccess(weights.name) { weights.writeText("replacement") })
        assertEquals("weights", weights.readText())
        assertTrue(gguf.isInitialized)

        assertTrue(load(manager, other) is AppResult.Error)
        assertEquals(0, litert.initializations)
        assertFalse(images(manager).tryAcquire(Any()))
        assertFalse(manager.reserveForAppServer(Any()))
        val lifetime = Job()
        try {
            assertFalse(manager.retainBenchmarkWork(lifetime))
        } finally {
            lifetime.complete()
        }
        assertFalse(manager.withStorageAccess(null) { error("must not reset mapped weights") })

        gguf.finishDeferredClose()
        assertTrue(manager.withStorageAccess(weights.name) { weights.delete() })
        val studio = Any()
        assertTrue(images(manager).tryAcquire(studio))
        images(manager).release(studio)
        assertTrue(load(manager, other) is AppResult.Success)
    }

    @Test
    fun switchingAwayFromGgufDoesNotInitializeAnotherFormatDuringDeferredClose() = runTest {
        val gguf = TestRuntime(ModelFormat.GGUF)
        val litert = TestRuntime(ModelFormat.LITERTLM)
        val manager = manager(gguf, litert)
        val localFile = files.newFile("switch.gguf")
        val next = files.newFile("switch.litertlm")
        assertTrue(load(manager, localFile) is AppResult.Success)
        gguf.deferFree = true

        assertTrue(load(manager, next) is AppResult.Error)
        assertEquals(1, gguf.closes)
        assertTrue(gguf.isInitialized)
        assertEquals(0, litert.initializations)
        assertFalse(manager.withStorageAccess(localFile.name) { error("must not unlink mapped weights") })

        gguf.finishDeferredClose()
        assertTrue(load(manager, next) is AppResult.Success)
        assertEquals(1, litert.initializations)
    }

    @Test
    fun deletingUnrelatedOrphanKeepsLoadedModelButDeletingItsFileUnloadsFirst() = runTest {
        val runtime = TestRuntime(ModelFormat.GGUF)
        val manager = manager(runtime)
        val mapped = files.newFile("mapped.gguf")
        val orphan = files.newFile("unrelated.gguf")
        assertTrue(load(manager, mapped) is AppResult.Success)
        assertTrue(manager.withStorageFileAccess(orphan) { check(orphan.delete()) })
        assertEquals(0, runtime.closes)
        assertTrue(manager.withStorageFileAccess(mapped) {
            check(!runtime.isInitialized)
            check(mapped.delete())
        })
        assertEquals(1, runtime.closes)
    }

    private suspend fun load(manager: ModelManager, file: File) =
        manager.loadModel(file.name, file, BackendPreference.CPU, cacheDir = files.root)

    private fun TestScope.manager(vararg runtimes: TestRuntime): ModelManager {
        val context = fakeStringContext()
        every { context.cacheDir } returns files.root
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = object : DispatcherProvider {
            override val io = dispatcher
            override val main = dispatcher
            override val default = dispatcher
        }
        return ModelManager(context, dispatchers, RuntimeRegistry(runtimes.toList()))
    }

    private fun images(engine: Any): ImageRuntimeReservation {
        assertTrue("image generation must share the production model manager", engine is ImageRuntimeReservation)
        return engine as ImageRuntimeReservation
    }

    private class TestRuntime(override val format: ModelFormat) : ModelRuntime {
        override val supportsToolCalling = false
        override var isInitialized = false
            private set
        var initializations = 0
            private set
        var closes = 0
            private set
        var afterAllocate: suspend () -> Unit = {}
        var beforeFree: suspend () -> Unit = {}
        var deferFree = false
        fun finishDeferredClose() {
            check(deferFree)
            deferFree = false
            isInitialized = false
        }
        override fun detectVisionSupport(modelFile: File) = false
        override suspend fun initialize(request: RuntimeInitRequest) {
            initializations++
            isInitialized = true
            afterAllocate()
        }
        var sessionFactory: (SessionRequest) -> ChatSession = { error("unused") }
        override fun createSession(request: SessionRequest): ChatSession = sessionFactory(request)
        override suspend fun close() {
            beforeFree()
            closes++
            if (!deferFree) isInitialized = false
        }
    }
}
