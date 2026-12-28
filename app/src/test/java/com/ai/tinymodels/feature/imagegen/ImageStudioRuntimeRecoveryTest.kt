package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.common.fakeStringContext
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.inference.ImageRuntimeAccess
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.domain.model.DownloadedModelFile
import com.ai.tinymodels.domain.model.FileDownloadStatus
import com.ai.tinymodels.domain.repository.SettingsRepository
import com.ai.tinymodels.feature.server.ServerDispatch
import com.ai.tinymodels.feature.server.ServerModel
import com.ai.tinymodels.feature.server.ServerRoute
import com.ai.tinymodels.feature.server.ServerTurnQueue
import com.ai.tinymodels.feature.server.ServerTurnSource
import io.mockk.Called
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImageStudioRuntimeRecoveryTest {
    private val dispatcher = StandardTestDispatcher()
    private val native = mockk<ModelManager>()
    private val models = mockk<ImageModelRepository>()
    private val images = mockk<GeneratedImageRepository>()
    private val settings = mockk<SettingsRepository>(relaxed = true)
    private val model = ImageModelCatalog.entries.first()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        mockkObject(MemoryUtils)
        every { MemoryUtils.totalRamBytes(any()) } returns 8L * 1024 * 1024 * 1024
        every { models.observeModels() } returns flowOf(listOf(mockk {
            every { id } returns model.id
            every { manifest } returns model
        }))
    }

    @After
    fun teardown() {
        unmockkObject(MemoryUtils)
        Dispatchers.resetMain()
    }

    @Test
    fun sharingPreflightDoesNotTouchTheImageEngineOrAnAdmittedApiTurn() = runTest(dispatcher) {
        val serverModel = ServerModel(
            DownloadedModelFile("org/model", "weights.gguf", FileDownloadStatus.DOWNLOADED, 0, "/models", null),
            "/models/weights.gguf",
        )
        val queue = ServerTurnQueue()
        val route = ServerRoute(Any(), serverModel, queue) { error("A Studio action must never switch models") }
        val release = CompletableDeferred<Unit>()
        ServerDispatch.install(route)
        try {
            val api = launch { queue.run(ServerTurnSource.API) { release.await() } }
            testScheduler.runCurrent()
            val before = ServerDispatch.state.value
            assertEquals(ServerTurnSource.API, before?.active)
            val vm = ImageGenerationViewModel(fakeStringContext(), models, images, settings, native, mockk(relaxed = true))
            testScheduler.runCurrent()
            vm.updatePrompt("A bicycle by the lake")
            vm.updateSeed("27")
            vm.generate(model, benchmark = false)
            vm.generate(model, benchmark = true)
            testScheduler.runCurrent()
            assertEquals(ImageRuntimeAccess.SERVER, vm.runtimeBlocker)
            assertEquals("27", vm.seed)
            assertEquals(before, ServerDispatch.state.value)
            assertEquals(true, api.isActive)
            coVerify { native wasNot Called }
        } finally {
            release.complete(Unit)
            route.close()
            ServerDispatch.remove(route)
        }
    }

    @Test
    fun generateFreesAnIdleTextModelAutomaticallyAndKeepsTheManualRetry() = runTest(dispatcher) {
        val vm = ImageGenerationViewModel(fakeStringContext(), models, images, settings, native, mockk(relaxed = true))
        every { native.isAppServerReserved } returns false
        every { native.imageRuntimeAccess() } returns ImageRuntimeAccess.CACHED_TEXT_MODEL
        // An idle model has no owner, so Generate frees it without asking. Here the cache
        // changed owner in between, so the release is refused and the blocker stays.
        coEvery { native.releaseIdleTextModelForImages() } returns false
        testScheduler.runCurrent()
        vm.updatePrompt("A bicycle by the lake")
        vm.updateSeed("27")
        vm.generate(model, benchmark = false)
        testScheduler.runCurrent()
        assertEquals(StudioError.BUSY, vm.error)
        assertEquals(ImageRuntimeAccess.CACHED_TEXT_MODEL, vm.runtimeBlocker)
        coVerify(exactly = 1) { native.releaseIdleTextModelForImages() }

        every { native.imageRuntimeAccess() } returns ImageRuntimeAccess.SERVER
        vm.releaseIdleModelAndRetry()
        testScheduler.runCurrent()
        coVerify(exactly = 2) { native.releaseIdleTextModelForImages() }
        assertEquals(StudioError.SERVER_SHARING, vm.error)
        assertEquals(ImageRuntimeAccess.SERVER, vm.runtimeBlocker)
        assertEquals("A bicycle by the lake", vm.prompt)
        assertEquals("27", vm.seed)
    }
}
