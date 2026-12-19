package com.ai.tinymodels.core.imagegen

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.imageio.ImageIO

class ImageGenerationEngineTest {
    @get:Rule val folder = TemporaryFolder()
    private val model by lazy { folder.modelDir() }
    private val output by lazy { folder.newFolder("output") }
    private val request = ImageGenerationRequest(prompt = "A sailboat", seed = 42)
    private val lease = TestReservation()
    private val backend = FakeImageBackend()

    private fun kotlinx.coroutines.test.TestScope.engine(
        ram: Int = 4096,
        free: () -> Long = { Long.MAX_VALUE },
    ) = ImageGenerationEngine(
        backend, lease, output, ram, StandardTestDispatcher(testScheduler), free,
    )

    @Test fun engineSerializesLoadAndGeneration() = runTest {
        val engine = engine()
        engine.load(testManifest(), model)
        backend.generateHook = { awaitCancellation() }
        val first = async { runCatching { engine.generate(request).collect() } }
        backend.started.await()
        val busy = ImageGenerationError.NativeFailed(ImageGenerationError.BUSY)
        assertEquals(busy, runCatching { engine.generate(request).collect() }.exceptionOrNull())
        assertEquals(busy, runCatching { engine.load(testManifest(), model) }.exceptionOrNull())
        assertEquals(1, backend.calls)
        engine.cancel()
        assertTrue(first.await().exceptionOrNull() is ImageGenerationError.Cancelled)
        assertEquals(1, backend.cancels)
        assertTrue(output.listFiles()!!.isEmpty())
        assertTrue(lease.held)
        engine.close()
        assertFalse(lease.held)
    }

    @Test fun progressAndOutputBelongOnlyToSuccessfulGeneration() = runTest {
        val engine = engine()
        engine.load(testManifest(), model)
        val events = engine.generate(request).toList()
        assertEquals(request, backend.lastRequest)
        assertEquals(1, events.first().step)
        assertEquals(request.steps, events.last().step)
        assertTrue(events.dropLast(1).all { it.outputPng == null })
        val png = requireNotNull(events.last().outputPng)
        assertNotNull(ImageIO.read(png))
        assertEquals(output, png.parentFile)
        engine.close()
        engine.close()
        assertEquals(1, backend.closes)
        assertTrue(png.isFile)
    }

    @Test fun malformedOutputIsNeverPublishedAndItsTemporaryFileIsRemoved() = runTest {
        val engine = engine()
        engine.load(testManifest(), model)
        backend.overridePng = "not a PNG".encodeToByteArray()
        val events = mutableListOf<ImageGenerationProgress>()
        assertTrue(runCatching { engine.generate(request).toList(events) }.isFailure)
        assertTrue(events.all { it.outputPng == null })
        assertTrue(output.listFiles()!!.isEmpty())
        engine.close()
    }

    @Test fun collectorCancellationWaitsForCleanupBeforeCloseReleasesLease() = runTest {
        val engine = engine()
        engine.load(testManifest(), model)
        val unwinding = CompletableDeferred<Unit>()
        val drain = CompletableDeferred<Unit>()
        backend.generateHook = {
            try {
                awaitCancellation()
            } finally {
                unwinding.complete(Unit)
                withContext(NonCancellable) { drain.await() }
            }
        }
        val collector = launch { engine.generate(request).collect() }
        backend.started.await()
        collector.cancel()
        unwinding.await()
        val close = launch { engine.close() }
        testScheduler.runCurrent()
        assertTrue(lease.held)
        assertEquals(0, backend.closes)
        drain.complete(Unit)
        collector.cancelAndJoin()
        close.join()
        assertEquals(1, backend.cancels)
        assertEquals(1, backend.closes)
        assertTrue(output.listFiles()!!.isEmpty())
        assertFalse(lease.held)
    }

    @Test fun failureDeletesOnlyNewOutputAndAllowsRetry() = runTest {
        val existing = File(output, "saved.png").also { it.writeText("keep") }
        val engine = engine()
        engine.load(testManifest(), model)
        backend.generateHook = { error("private backend exception") }
        val error = runCatching { engine.generate(request).collect() }.exceptionOrNull()
        assertTrue(error is ImageGenerationError.NativeFailed)
        assertEquals(listOf(existing), output.listFiles()!!.toList())
        backend.generateHook = {}
        engine.generate(request).collect()
        assertEquals(2, backend.calls)
        engine.close()
    }

    @Test fun loadFailureReleasesOnlyOwnedLeaseAndCloseFailureRetainsIt() = runTest {
        val engine = engine()
        lease.held = true
        val busy = runCatching { engine.load(testManifest(), model) }.exceptionOrNull()
        assertEquals(ImageGenerationError.NativeFailed(ImageGenerationError.BUSY), busy)
        assertEquals(0, backend.loads)
        assertTrue(lease.held)
        lease.held = false
        backend.loadHook = { throw UnsatisfiedLinkError() }
        val missing = runCatching { engine.load(testManifest(), model) }.exceptionOrNull()
        assertTrue(missing is ImageGenerationError.BackendUnavailable)
        assertEquals(1, backend.closes)
        assertFalse(lease.held)
        backend.loadHook = {}
        engine.load(testManifest(), model)
        backend.closeHook = { error("not closed") }
        assertTrue(runCatching { engine.close() }.isFailure)
        assertTrue(lease.held)
        backend.closeHook = {}
        engine.close()
        assertFalse(lease.held)
    }

    @Test fun resourceGuardsAndClampNotesPreventSilentGeneration() = runTest {
        val lowRam = runCatching { engine(ram = 2048).load(testManifest(), model) }.exceptionOrNull()
        assertTrue(lowRam is ImageGenerationError.LowRam)
        var available = 10L
        val engine = engine(free = { available })
        assertTrue(runCatching { engine.load(testManifest(), model) }.exceptionOrNull() is ImageGenerationError.LowStorage)
        assertEquals(0, backend.loads)
        available = Long.MAX_VALUE
        engine.load(testManifest(), model)
        val adjustment = runCatching { engine.generate(request.copy(width = 500)).collect() }.exceptionOrNull()
        assertTrue(adjustment is ImageGenerationError.AdjustmentRequired)
        available = 0
        val lowDisk = runCatching { engine.generate(request).collect() }.exceptionOrNull()
        assertTrue(lowDisk is ImageGenerationError.LowStorage)
        assertEquals(0, backend.calls)
        engine.close()
    }

    @Test fun cancelDuringPreflightPreventsNativeLoadAndDoesNotPoisonRetry() = runTest {
        lateinit var engine: ImageGenerationEngine
        var cancel = true
        engine = engine(free = {
            if (cancel) engine.cancel()
            Long.MAX_VALUE
        })
        val error = runCatching { engine.load(testManifest(), model) }.exceptionOrNull()
        assertTrue(error is ImageGenerationError.Cancelled)
        assertEquals(0, backend.loads)
        assertFalse(lease.held)
        cancel = false
        engine.load(testManifest(), model)
        assertEquals(1, backend.loads)
        engine.close()
    }

    @Test fun corruptWeightsNeverReachBackend() = runTest {
        File(model, checkpoint.name).writeText("bad")
        val engine = engine()
        val error = runCatching { engine.load(testManifest(), model) }.exceptionOrNull()
        assertTrue(error is ImageGenerationError.InvalidModel)
        assertEquals(0, backend.loads)
        assertFalse(lease.held)
    }


    @Test fun failedCancelSignalStillDrainsWorkerAndClosesBeforeReleasing() = runTest {
        val engine = engine()
        engine.load(testManifest(), model)
        backend.generateHook = { awaitCancellation() }
        backend.cancelHook = { throw UnsatisfiedLinkError("missing cancellation entry point") }
        val first = async { runCatching { engine.generate(request).collect() } }
        backend.started.await()
        engine.close()
        assertTrue(first.await().exceptionOrNull() is ImageGenerationError.Cancelled)
        assertTrue(output.listFiles()!!.isEmpty())
        assertEquals(1, backend.closes)
        assertFalse(lease.held)
    }

    @Test fun installedWeightsNeedOnlyPngWorkspaceInsteadOfAnotherDownloadReserve() = runTest {
        val margin = 32L * 1024 * 1024
        var available = margin - 1
        val engine = engine(free = { available })
        assertTrue(runCatching { engine.load(testManifest(), model) }.exceptionOrNull() is ImageGenerationError.LowStorage)
        assertEquals(0, backend.loads)
        available = margin
        engine.load(testManifest(), model)
        assertTrue(engine.generate(request).toList().last().outputPng?.isFile == true)
        available = margin - 1
        assertTrue(runCatching { engine.generate(request).collect() }.exceptionOrNull() is ImageGenerationError.LowStorage)
        assertEquals(1, backend.calls)
        engine.close()
    }

    private class TestReservation : ImageRuntimeReservation {
        var held = false
        private var current: Any? = null

        override suspend fun tryAcquire(owner: Any): Boolean {
            if (held) return false
            held = true
            current = owner
            return true
        }

        override suspend fun release(owner: Any) {
            check(current === owner)
            held = false
            current = null
        }
    }
}
