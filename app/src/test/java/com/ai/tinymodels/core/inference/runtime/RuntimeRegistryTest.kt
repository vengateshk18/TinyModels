package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.domain.model.ModelFormat
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Format dispatch: each executable format resolves to exactly one runtime;
 * everything else resolves to null so ModelManager can fail fast with the
 * "not supported yet" message instead of an opaque native error.
 *
 * MediaPipe (`.task`) was removed from the build, so only LiteRT-LM and GGUF
 * have a runtime now.
 */
class RuntimeRegistryTest {

    private class FakeRuntime(override val format: ModelFormat) : ModelRuntime {
        override val supportsToolCalling: Boolean = false
        override val isInitialized: Boolean = false
        override fun detectVisionSupport(modelFile: File): Boolean = false
        override suspend fun initialize(request: RuntimeInitRequest) = Unit
        override fun createSession(request: SessionRequest): ChatSession = error("unused")
        override suspend fun close() = Unit
    }

    private val litert = FakeRuntime(ModelFormat.LITERTLM)
    private val gguf = FakeRuntime(ModelFormat.GGUF)
    private val registry = RuntimeRegistry(listOf(litert, gguf))

    @Test fun `litertlm resolves to the litert runtime`() {
        assertSame(litert, registry.runtimeFor(ModelFormat.LITERTLM))
    }

    @Test fun `gguf resolves to the gguf runtime`() {
        assertSame(gguf, registry.runtimeFor(ModelFormat.GGUF))
    }

    @Test fun `task and tflite have no runtime`() {
        assertNull(registry.runtimeFor(ModelFormat.TASK))
        assertNull(registry.runtimeFor(ModelFormat.TFLITE))
    }

    @Test fun `supported formats are exactly the registered ones`() {
        assertEquals(setOf(ModelFormat.LITERTLM, ModelFormat.GGUF), registry.supportedFormats)
    }
}
