package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.common.fakeStringContext
import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.core.inference.ImageRuntimeAccess
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.data.imagegen.GeneratedImageRepository
import com.ai.tinymodels.data.imagegen.ImageModelRepository
import com.ai.tinymodels.domain.repository.SettingsRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.Dispatchers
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
        }))
    }

    @After
    fun teardown() {
        unmockkObject(MemoryUtils)
        Dispatchers.resetMain()
    }

    @Test
    fun cachedBlockerOffersReleaseButOnlyConfirmationCanReleaseAndRetry() = runTest(dispatcher) {
        val vm = ImageGenerationViewModel(fakeStringContext(), models, images, settings, native)
        every { native.imageRuntimeAccess() } returns ImageRuntimeAccess.CACHED_TEXT_MODEL
        // The cache changed while the confirmation was open; recovery must respect the new owner.
        coEvery { native.releaseIdleTextModelForImages() } returns false
        testScheduler.runCurrent()
        vm.updatePrompt("A bicycle by the lake")
        vm.updateSeed("27")
        vm.generate(model, benchmark = false)
        testScheduler.runCurrent()
        assertEquals(StudioError.BUSY, vm.error)
        assertEquals(ImageRuntimeAccess.CACHED_TEXT_MODEL, vm.runtimeBlocker)
        coVerify(exactly = 0) { native.releaseIdleTextModelForImages() }

        every { native.imageRuntimeAccess() } returns ImageRuntimeAccess.SERVER
        vm.releaseIdleModelAndRetry()
        testScheduler.runCurrent()
        coVerify(exactly = 1) { native.releaseIdleTextModelForImages() }
        assertEquals(ImageRuntimeAccess.SERVER, vm.runtimeBlocker)
        assertEquals("A bicycle by the lake", vm.prompt)
        assertEquals("27", vm.seed)
    }
}
