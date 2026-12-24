package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.domain.model.BackendPreference
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GgufEngineSelectorTest {
    @get:Rule val folder = TemporaryFolder()
    private val own = mockk<LlamaRuntime>(relaxed = true)
    private val bundled = mockk<GgufRuntime>(relaxed = true)
    private var architecture: String? = "llama"
    private lateinit var selector: GgufEngineSelector
    private lateinit var model: File

    @Before fun setUp() {
        model = folder.newFile("model.gguf")
        selector = GgufEngineSelector(own, bundled) { architecture }
    }

    private fun request(vision: Boolean = false) =
        RuntimeInitRequest(model, BackendPreference.CPU, 2048, folder.root, vision)

    @Test fun textModelsUseOurEngine() = runTest {
        selector.initialize(request())
        coVerify { own.initialize(any()) }
        coVerify(exactly = 0) { bundled.initialize(any()) }
    }

    @Test fun photoModelsUseOurEngine() = runTest {
        selector.initialize(request(vision = true))
        coVerify { own.initialize(match { it.enableVision }) }
        coVerify(exactly = 0) { bundled.initialize(any()) }
    }

    @Test fun aPhotoModelOurEngineCannotLoadGoesToTheBundledOne() = runTest {
        coEvery { own.initialize(any()) } throws IllegalStateException("unknown mmproj")
        selector.initialize(request(vision = true))
        coVerify { bundled.initialize(match { it.enableVision }) }
    }

    @Test fun aModelOurEngineCannotLoadGoesToTheBundledOne() = runTest {
        coEvery { own.initialize(any()) } throws IllegalStateException("no")
        selector.initialize(request())
        coVerify { bundled.initialize(any()) }
    }

    @Test fun aMissingNativeLibraryAlsoGoesToTheBundledOne() = runTest {
        coEvery { own.initialize(any()) } throws UnsatisfiedLinkError("missing")
        selector.initialize(request())
        coVerify { bundled.initialize(any()) }
    }

    @Test fun lfm3NeverReachesTheBundledEngineThatCrashesOnIt() = runTest {
        architecture = "lfm3"
        coEvery { own.initialize(any()) } throws IllegalStateException("no memory")
        assertEquals("no memory", runCatching { selector.initialize(request()) }.exceptionOrNull()?.message)
        assertEquals("no memory", runCatching { selector.initialize(request(vision = true)) }.exceptionOrNull()?.message)
        coVerify(exactly = 0) { bundled.initialize(any()) }
    }

    @Test fun photosAreOfferedWhenTheModelHasAPhotoFile() {
        assertFalse(selector.detectVisionSupport(model))
        every { own.detectVisionSupport(any()) } returns true
        assertTrue(selector.detectVisionSupport(model))
        architecture = "lfm3"
        assertTrue(selector.detectVisionSupport(model))
    }

    @Test fun leavingDuringALoadDoesNotStartAnother() = runTest {
        coEvery { own.initialize(any()) } throws CancellationException("left")
        assertTrue(runCatching { selector.initialize(request()) }.exceptionOrNull() is CancellationException)
        coVerify(exactly = 0) { bundled.initialize(any()) }
    }

    @Test fun aLoadThatKilledTheAppUsesTheBundledEngineNextTime() = runTest {
        NativeLoadGuard(File(folder.root, GgufEngineSelector.GUARD_DIR).apply { mkdirs() }, 2048).markStarted(request())
        selector.initialize(request())
        coVerify { bundled.initialize(any()) }
        coVerify(exactly = 0) { own.initialize(any()) }
    }

    @Test fun theOtherEngineIsFreedBeforeLoading() = runTest {
        coEvery { own.initialize(any()) } throws IllegalStateException("no") andThen Unit
        selector.initialize(request())
        selector.initialize(request())
        coVerifyOrder { bundled.initialize(any()); bundled.close(); own.initialize(any()) }
    }

    @Test fun closingFreesBothEngines() = runTest {
        selector.initialize(request())
        every { own.holdsNativeResources } returns true
        every { bundled.holdsNativeResources } returns true
        selector.close()
        coVerify { own.close(); bundled.close() }
        assertFalse(selector.isInitialized)
    }

    @Test fun reportsTheActiveEngine() = runTest {
        every { own.isInitialized } returns true
        every { own.extractedMaxTokens() } returns 4096
        assertFalse(selector.isInitialized)
        selector.initialize(request())
        assertTrue(selector.isInitialized)
        assertEquals(4096, selector.extractedMaxTokens())
    }

    @Test fun memoryHeldByEitherEngineIsReported() {
        every { bundled.holdsNativeResources } returns true
        assertTrue(selector.holdsNativeResources)
    }

    @Test fun onlyTheBundledEngineIgnoresASamplerPerReply() = runTest {
        every { own.acceptsSampler } returns true
        every { bundled.acceptsSampler } returns false
        selector.initialize(request())
        assertTrue(selector.acceptsSampler)
        coEvery { own.initialize(any()) } throws IllegalStateException("no")
        selector.initialize(request())
        assertFalse(selector.acceptsSampler)
    }
}
