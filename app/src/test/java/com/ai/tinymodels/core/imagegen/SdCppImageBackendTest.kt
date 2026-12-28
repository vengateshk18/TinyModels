package com.ai.tinymodels.core.imagegen

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SdCppImageBackendTest {
    @get:Rule val folder = TemporaryFolder()
    private val request = ImageGenerationRequest("A small cat 🐈", negativePrompt = "blurry", seed = 42)

    private class Bridge : SdBridge {
        var loadCode = 0
        var vulkanCode = 7
        var vulkanLoads = 0
        var cpuLoads = 0
        var closeCount = 0
        var cancelCount = 0
        val entered = CompletableDeferred<Unit>()
        val finish = CountDownLatch(1)
        var block = false
        var generateCode = 0
        var nativeSteps: Int? = null
        var rendering = false
        var seen: ImageGenerationRequest? = null

        override fun isAvailable() = true
        override fun load(paths: Map<ImageFileRole, String>, threads: Int, out: LongArray): Int {
            cpuLoads++
            check(paths.getValue(ImageFileRole.CHECKPOINT).endsWith(checkpoint.name))
            check(threads in 1..4)
            if (loadCode == 0) out[0] = 123
            return loadCode
        }
        override fun loadVulkan(paths: Map<ImageFileRole, String>, threads: Int, out: LongArray): Int {
            vulkanLoads++
            if (vulkanCode == 0) out[0] = 123
            return vulkanCode
        }
        override fun generate(
            handle: Long, run: Long, request: ImageGenerationRequest,
            output: File, progress: SdProgress,
        ): Int {
            check(handle == 123L && run > 0)
            seen = request
            rendering = true
            output.writeText("partial")
            progress.step(1, nativeSteps ?: request.steps)
            entered.complete(Unit)
            if (block) check(finish.await(5, TimeUnit.SECONDS))
            rendering = false
            if (block) return 4
            if (generateCode != 0) return generateCode
            output.writeText("complete")
            return 0
        }
        override fun cancel(handle: Long, run: Long) {
            cancelCount++
            finish.countDown()
        }
        override fun close(handle: Long) {
            check(!rendering)
            closeCount++
        }
    }

    @Test fun acceleratedLoadSelectsVulkanAndNeverLoadsCpuToo() = runBlocking {
        val bridge = Bridge().apply { vulkanCode = 0 }
        val backend = SdCppImageBackend(bridge, preferVulkan = true)
        backend.load(testManifest(), folder.modelDir())
        assertEquals(ImageBackendType.SDCPP_VULKAN, backend.type)
        assertEquals(1, bridge.vulkanLoads)
        assertEquals(0, bridge.cpuLoads)
        backend.close()
        assertEquals(1, bridge.closeCount)
    }

    @Test fun unavailableGpuFallsBackToCpuButCancellationDoesNot() = runBlocking {
        val bridge = Bridge().apply { vulkanCode = 7 }
        val backend = SdCppImageBackend(bridge, preferVulkan = true)
        val fixture = folder.modelDir()
        backend.load(testManifest(), fixture)
        assertEquals(ImageBackendType.SDCPP_CPU, backend.type)
        assertEquals(1, bridge.vulkanLoads)
        assertEquals(1, bridge.cpuLoads)
        backend.close()
        val cancelled = Bridge().apply { vulkanCode = 4 }
        val failure = runCatching { SdCppImageBackend(cancelled, true).load(testManifest(), fixture) }.exceptionOrNull()
        assertTrue("Expected native cancellation, got $failure", failure is ImageGenerationError.Cancelled)
        assertEquals(0, cancelled.cpuLoads)
    }

    @Test fun strictGpuFailureNeverStartsCpuWithinGpuAttempt() = runBlocking {
        val bridge = Bridge().apply { vulkanCode = 7 }
        val backend = SdCppImageBackend(bridge, preferVulkan = true, allowLoadFallback = false)
        val failure = runCatching { backend.load(testManifest(), folder.modelDir()) }.exceptionOrNull()
        assertTrue("Got $failure", failure is ImageGenerationError.BackendUnavailable)
        assertEquals(1, bridge.vulkanLoads)
        assertEquals(0, bridge.cpuLoads)
        backend.close()
    }

    @Test fun forcedCpuNeverProbesGpu() = runBlocking {
        val bridge = Bridge().apply { vulkanCode = 0 }
        val backend = SdCppImageBackend(bridge, false)
        backend.load(testManifest(), folder.modelDir())
        assertEquals(0, bridge.vulkanLoads)
        assertEquals(1, bridge.cpuLoads)
        backend.close()
    }

    @Test fun missingNativeLibraryIsRecoverable() = runBlocking {
        val failure = runCatching { SdCppImageBackend().load(testManifest(), folder.modelDir()) }.exceptionOrNull()
        assertTrue(failure is ImageGenerationError.BackendUnavailable)
    }

    @Test fun nativeAllocationFailureIsLowRam() = runBlocking {
        val backend = SdCppImageBackend(Bridge().apply { loadCode = 3 })
        val failure = runCatching { backend.load(testManifest(), folder.modelDir()) }.exceptionOrNull()
        assertTrue("Got $failure", failure is ImageGenerationError.LowRam)
    }

    @Test fun forwardsRequestAndProgressAndReleasesOnce() = runBlocking {
        val bridge = Bridge()
        val backend = SdCppImageBackend(bridge)
        backend.load(testManifest(), folder.modelDir())
        val output = folder.newFile()
        val events = backend.generate(request, output).toList()
        assertEquals(request, bridge.seen)
        assertEquals("complete", output.readText())
        assertEquals(listOf(1, request.steps), events.map { it.step })
        assertTrue(events.all { it.outputPng == null && it.totalSteps == request.steps && it.elapsedMs >= 0 })
        backend.close()
        backend.close()
        assertEquals(1, bridge.closeCount)
    }

    /** Starting from a picture skips the first steps, so the engine counts fewer than requested. */
    @Test fun progressFollowsTheStepsTheEngineReallyRuns() = runBlocking {
        val bridge = Bridge().apply { nativeSteps = 12 }
        val backend = SdCppImageBackend(bridge)
        backend.load(testManifest(), folder.modelDir())
        val fromPicture = request.copy(startImage = StartImage(ByteArray(request.width * request.height * 3), .6f))
        val events = backend.generate(fromPicture, folder.newFile()).toList()
        assertEquals(ImageGenerationProgress(1, 12, events.first().elapsedMs), events.first())
        assertEquals(events.last().step, events.last().totalSteps)
        backend.close()
    }

    @Test fun cancellationWaitsForNativeAndDeletesPartialImage() = runBlocking {
        val bridge = Bridge().apply { block = true }
        val backend = SdCppImageBackend(bridge)
        backend.load(testManifest(), folder.modelDir())
        val output = folder.newFile()
        val task = async(Dispatchers.Default) { runCatching { backend.generate(request, output).collect() } }
        withTimeout(3000) { bridge.entered.await() }
        backend.cancel()
        assertTrue(task.await().exceptionOrNull() is ImageGenerationError.Cancelled)
        backend.close()
        assertEquals(1, bridge.closeCount)
        assertFalse(output.exists())
    }

    @Test fun cancelledCollectorSignalsNativeBeforeReturning() = runBlocking {
        val bridge = Bridge().apply { block = true }
        val backend = SdCppImageBackend(bridge)
        backend.load(testManifest(), folder.modelDir())
        val output = folder.newFile()
        val task = launch(Dispatchers.Default) { backend.generate(request, output).collect() }
        withTimeout(3000) { bridge.entered.await() }
        task.cancelAndJoin()
        backend.close()
        assertTrue(bridge.cancelCount > 0)
        assertFalse(output.exists())
    }

    @Test fun standaloneNativeCancellationAndLowStorageDeletePartialFiles() = runBlocking {
        val bridge = Bridge()
        val backend = SdCppImageBackend(bridge)
        backend.load(testManifest(), folder.modelDir())
        listOf(4, 5).forEach { code ->
            val output = folder.newFile()
            bridge.generateCode = code
            val failure = runCatching { backend.generate(request, output).collect() }.exceptionOrNull()
            if (code == 4) assertTrue(failure is ImageGenerationError.Cancelled)
            else assertTrue(failure is ImageGenerationError.LowStorage)
            assertFalse(output.exists())
        }
        backend.close()
    }

    @Test fun refusesToOverwriteAnExistingImage() = runBlocking {
        val backend = SdCppImageBackend(Bridge())
        backend.load(testManifest(), folder.modelDir())
        val saved = folder.newFile().apply { writeText("already saved") }
        val failure = runCatching { backend.generate(request, saved).collect() }.exceptionOrNull()
        assertTrue(failure is ImageGenerationError.NativeFailed)
        assertEquals("already saved", saved.readText())
        backend.close()
    }
}
