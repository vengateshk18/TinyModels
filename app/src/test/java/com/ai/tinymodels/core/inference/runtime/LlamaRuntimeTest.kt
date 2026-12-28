package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.inference.InferenceException
import com.ai.tinymodels.domain.model.BackendPreference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LlamaRuntimeTest {
    @get:Rule val folder = TemporaryFolder()
    private val api = FakeLlamaApi()
    private val memory = MemoryUtils.MemorySnapshot(totalBytes = 8L shl 30, availableBytes = 4L shl 30, lowMemory = false, thresholdBytes = 0)
    private val runtime = LlamaRuntime(api) { memory }
    private fun request(tokens: Int = 3000) =
        RuntimeInitRequest(folder.root.resolve("m.gguf").apply { writeText("x") }, BackendPreference.CPU, tokens, folder.root, false)

    @Test fun loadsAndReportsTheRealWindow() = runBlocking {
        runtime.initialize(request())
        assertTrue(runtime.isInitialized)
        assertTrue(runtime.holdsNativeResources)
        assertEquals(3000, runtime.extractedMaxTokens())
    }

    @Test fun aSecondLoadFreesTheFirstModelBeforeItStarts() = runBlocking {
        runtime.initialize(request())
        runtime.initialize(request())
        assertEquals(listOf("load", "stop", "free", "load"), api.events)
    }

    @Test fun aPhotoModelLoadsItsProjector() = runBlocking {
        val request = request()
        val projector = folder.root.resolve("mmproj-m.gguf").apply { writeText("x") }
        assertTrue(runtime.detectVisionSupport(request.modelFile))
        runtime.initialize(request)
        assertNull("not asked for", api.projector)
        api.compacts = false
        runtime.initialize(request.copy(enableVision = true))
        assertEquals(projector.absolutePath, api.projector)
    }

    private fun photoRequest(content: String = "original"): RuntimeInitRequest {
        val file = folder.root.resolve("mmproj-m.gguf")
        if (!file.exists() || file.readText() != content) file.writeText(content)
        return request().copy(enableVision = true)
    }

    @Test fun theFastPhotoReaderIsMadeOnceAndThenReused() = runBlocking {
        runtime.initialize(photoRequest())
        val fast = api.projector!!
        assertEquals("small", java.io.File(fast).readText())
        assertTrue(fast.startsWith(folder.root.resolve(LlamaRuntime.PHOTO_READER_DIR).path))
        runtime.initialize(photoRequest())
        assertEquals(fast, api.projector)
        assertEquals(1, api.events.count { it == "compact" })
    }

    @Test fun anotherPhotoReaderReplacesTheOldOne() = runBlocking {
        runtime.initialize(photoRequest())
        val old = java.io.File(api.projector!!)
        runtime.initialize(photoRequest("another one"))
        assertFalse("half a gigabyte each", old.exists())
        assertEquals(1, old.parentFile!!.list()!!.size)
    }

    @Test fun aFastReaderThatDoesNotLoadIsDroppedForTheOriginal() = runBlocking {
        val request = photoRequest()
        runtime.initialize(request)
        api.refuses = api.projector
        runtime.initialize(request)
        assertEquals(folder.root.resolve("mmproj-m.gguf").absolutePath, api.projector)
        assertFalse(java.io.File(api.refuses!!).exists())
    }

    @Test fun closeFreesTheModel() = runBlocking {
        runtime.initialize(request())
        runtime.close()
        runtime.close()
        assertEquals(1, api.events.count { it == "free" })
        assertFalse(runtime.isInitialized)
        assertFalse(runtime.holdsNativeResources)
        assertNull(runtime.extractedMaxTokens())
        assertTrue(runCatching { runtime.createSession(SessionRequest(2048)) }.exceptionOrNull() is InferenceException)
    }

    /** A C++ crash cannot be caught, so the next try must not ask for the same again. */
    @Test fun aModelThatKilledTheAppOpensWithASmallerContextNextTime() = runBlocking {
        val guard = NativeLoadGuard(folder.root.resolve(LlamaRuntime.GUARD_DIR).apply { mkdirs() }, 2048)
        guard.markStarted(request(8192))
        runtime.initialize(request(8192))
        assertEquals(2048, runtime.extractedMaxTokens())
        runtime.initialize(request(8192).copy(contextMemory = memory))
        assertEquals("also when the app picks the size", 2048, runtime.extractedMaxTokens())
    }

    @Test fun aLoadThatEndsNormallyIsNotRememberedAsACrash() = runBlocking {
        runtime.initialize(request(8192))
        api.loadFailure = IllegalStateException("bad file")
        assertTrue(runCatching { runtime.initialize(request(8192)) }.exceptionOrNull() is InferenceException)
        api.loadFailure = null
        runtime.initialize(request(8192))
        assertTrue(runtime.extractedMaxTokens()!! > 2048)
    }

    @Test fun aMissingNativeLibraryIsAnErrorTheAppCanShow() = runBlocking {
        api.loadFailure = UnsatisfiedLinkError("missing")
        assertTrue(runCatching { runtime.initialize(request()) }.exceptionOrNull() is InferenceException)
        assertFalse(runtime.isInitialized)
    }

    @Test fun usesFourThreadsAtMostAndTwoAtLeast() {
        assertEquals(2, LlamaRuntime.threadsFor(1))
        assertEquals(2, LlamaRuntime.threadsFor(4))
        assertEquals(4, LlamaRuntime.threadsFor(8))
        assertEquals(4, LlamaRuntime.threadsFor(12))
    }
}
