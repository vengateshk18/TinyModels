package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.common.AppResult
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.common.fakeStringContext
import com.ai.tinymodels.core.inference.ModelManager
import com.ai.tinymodels.domain.model.BackendPreference
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.ModelInfo
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.unmockkConstructor
import io.mockk.unmockkObject
import java.io.File
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LitertContextLoadingTest {
    @get:Rule val files = TemporaryFolder()

    @Before
    fun mockNativeCallsAndDeviceMemory() {
        mockkObject(MemoryUtils, ModelInfo.Companion)
        mockkConstructor(Engine::class)
        every { anyConstructed<Engine>().initialize() } just Runs
        every { anyConstructed<Engine>().close() } just Runs
        availableRam(mib = 5_000)
    }

    @After
    fun restoreNativeCallsAndDeviceMemory() {
        unmockkConstructor(Engine::class)
        unmockkObject(MemoryUtils, ModelInfo.Companion)
    }

    @Test
    fun previouslyDownloadedModelUsesItsFileLimitInPlace() = runTest {
        val file = files.newFile("already-downloaded.litertlm").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        modelInfo(file, limit = 4096)

        val modelManager = manager()
        assertEquals(4096, load(modelManager, file))
        assertEquals(4096, modelManager.activeMaxNumTokens)
        assertArrayEquals(byteArrayOf(1, 2, 3), file.readBytes())
    }

    @Test
    fun freshRamSnapshotCanReduceTheSameExportOnNextLoad() = runTest {
        val file = files.newFile("model.litertlm")
        modelInfo(file, limit = 8192)
        val modelManager = manager()
        assertEquals(8192, load(modelManager, file))
        modelManager.unloadModel()

        availableRam(mib = 900)
        assertEquals(2048, load(modelManager, file))
    }

    @Test
    fun detectedLimitCanBeBelowTheLegacyFallback() = runTest {
        val file = files.newFile("short.litertlm")
        modelInfo(file, limit = 1024)

        assertEquals(1024, load(manager(), file))
    }

    @Test
    fun inspectionFailureUses2048EvenWhenTheFilenameSuggestsMore() = runTest {
        val file = files.newFile("older_ctx8192.litertlm")
        every { ModelInfo.from(file.absolutePath) } throws IllegalArgumentException("No model info")

        assertEquals(2048, load(manager(), file, requested = 8192))
    }

    @Test
    fun fixedExportKeepsAConservativeRuntimeBudget() = runTest {
        val file = files.newFile("fixed.litertlm")
        modelInfo(file, limit = 8192, dynamic = false)

        assertEquals(2048, load(manager(), file, requested = 8192))
    }

    @Test
    fun benchmarkKeepsItsFixedContextEvenWhenRamAllowsMore() = runTest {
        val file = files.newFile("model.litertlm")
        modelInfo(file, limit = 8192)
        val modelManager = manager()

        val result = modelManager.loadModel(file.name, file, BackendPreference.CPU, autoSizeContext = false)

        check(result is AppResult.Success) { "The model should load. Got $result" }
        assertEquals(2048, result.data.maxNumTokens)
    }

    @Test
    fun replacingAnExportAtTheSamePathInvalidatesItsCachedCapacity() = runTest {
        val file = files.newFile("replaced.litertlm")
        modelInfo(file, limit = 8192)
        val modelManager = manager()
        assertEquals(8192, load(modelManager, file))
        modelManager.unloadModel()

        file.writeBytes(byteArrayOf(1, 2, 3))
        modelInfo(file, limit = 4096)

        assertEquals(4096, load(modelManager, file))
    }

    @Test
    fun enlargedAllocationFailureRetriesAt2048OnTheSameBackend() = runTest {
        val file = files.newFile("model.litertlm")
        modelInfo(file, limit = 8192)
        var attempts = 0
        every { anyConstructed<Engine>().initialize() } answers {
            attempts++
            if (attempts == 1) throw IllegalStateException("KV cache allocation failed")
        }

        val modelManager = manager()
        assertEquals(2048, load(modelManager, file))
        assertEquals(2, attempts)
    }

    private fun availableRam(mib: Long) {
        every { MemoryUtils.snapshot(any()) } returns MemoryUtils.MemorySnapshot(
            availableBytes = mib * 1024 * 1024,
            totalBytes = 8L * 1024 * 1024 * 1024,
            lowMemory = false,
            thresholdBytes = 300L * 1024 * 1024
        )
    }

    private fun modelInfo(file: File, limit: Int, dynamic: Boolean = true) {
        val info = mockk<ModelInfo.Llm>()
        every { info.maxContextTokens() } returns limit
        every { info.isDynamicContext() } returns dynamic
        every { info.close() } just Runs
        every { ModelInfo.from(file.absolutePath) } returns info
    }

    private fun TestScope.manager(): ModelManager {
        val context = fakeStringContext()
        every { context.cacheDir } returns files.root
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = object : DispatcherProvider {
            override val io = dispatcher
            override val main = dispatcher
            override val default = dispatcher
        }
        return ModelManager(context, dispatchers, RuntimeRegistry(listOf(LitertLmRuntime(dispatchers))))
    }

    private suspend fun load(manager: ModelManager, file: File, requested: Int = 2048): Int {
        val result = manager.loadModel(file.name, file, BackendPreference.CPU, maxNumTokens = requested)
        check(result is AppResult.Success) { "The model should load. Got $result" }
        return result.data.maxNumTokens
    }
}
