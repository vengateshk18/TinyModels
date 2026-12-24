package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.domain.model.BackendPreference
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeLoadGuardTest {
    private val dir: File = Files.createTempDirectory("guard").toFile()
    private val model = File(dir, "gemma.litertlm").apply { writeText("weights") }
    private fun request(backend: BackendPreference = BackendPreference.GPU, tokens: Int = 8192) =
        RuntimeInitRequest(model, backend, tokens, dir, enableVision = false)

    @Test
    fun `a load that returns or throws leaves nothing behind`() {
        val guard = NativeLoadGuard(dir, defaultTokens = 2048)
        assertEquals(request(), guard.plan(request()))
        guard.attempt(request()) { }
        runCatching { guard.attempt(request()) { error("load failed in Kotlin") } }
        assertEquals(request(), NativeLoadGuard(dir, 2048).plan(request()))
    }

    @Test
    fun `a load that killed the process falls back to cpu and the default context next time`() {
        // Simulate a native abort: the marker is written and the process never returns.
        NativeLoadGuard(dir, 2048).markStarted(request())
        val afterCrash = NativeLoadGuard(dir, 2048)
        val safer = afterCrash.plan(request())
        assertEquals(BackendPreference.CPU, safer.backend)
        assertEquals(2048, safer.maxNumTokens)
        assertTrue(safer.contextMemory == null)
        // It stays safe on later launches too, not just the next one.
        assertEquals(BackendPreference.CPU, NativeLoadGuard(dir, 2048).plan(request()).backend)
    }

    @Test
    fun `a crash with one model never downgrades another`() {
        NativeLoadGuard(dir, 2048).markStarted(request())
        val other = File(dir, "qwen.litertlm").apply { writeText("other weights") }
        val guard = NativeLoadGuard(dir, 2048)
        val otherRequest = RuntimeInitRequest(other, BackendPreference.GPU, 8192, dir, enableVision = false)
        assertEquals(otherRequest, guard.plan(otherRequest))
    }

    @Test
    fun `a replaced model file gets a fresh chance`() {
        NativeLoadGuard(dir, 2048).markStarted(request())
        model.writeText("new weights, a different size")
        assertEquals(BackendPreference.GPU, NativeLoadGuard(dir, 2048).plan(request()).backend)
    }

    @Test
    fun `an unreadable guard folder never blocks loading`() {
        val missing = File(dir, "missing/nested")
        val guard = NativeLoadGuard(missing, 2048)
        assertEquals(request(), guard.plan(request()))
        assertFalse(guard.attempt(request()) { false })
    }
}
