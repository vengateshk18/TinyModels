package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.domain.model.BackendPreference
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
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
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Some graphics chips can run a model but not the part of it that reads photos. */
class LitertVisionFallbackTest {
    @get:Rule val files = TemporaryFolder()
    private val refusal = IllegalStateException(
        "Failed to create conversation: INTERNAL: ERROR: [third_party/odml/litert_lm/runtime/executor/vision_litert_compiled_model_executor.cc:435]"
    )
    private val runtime = LitertLmRuntime(object : DispatcherProvider {
        override val main = Dispatchers.Unconfined
        override val io = Dispatchers.Unconfined
        override val default = Dispatchers.Unconfined
    })

    @Before fun mockEngine() {
        mockkConstructor(Engine::class)
        mockkObject(ModelInfo.Companion)
        every { ModelInfo.from(any()) } throws IllegalArgumentException("No model info")
        every { anyConstructed<Engine>().initialize() } just Runs
        every { anyConstructed<Engine>().close() } just Runs
    }
    @After fun restore() {
        unmockkConstructor(Engine::class)
        unmockkObject(ModelInfo.Companion)
    }

    private fun request(vision: Boolean = true, backend: BackendPreference = BackendPreference.GPU) = RuntimeInitRequest(
        files.newFile("m-${System.nanoTime()}.litertlm"), backend, 2048, files.root, enableVision = vision
    )

    @Test fun `photos are read on the processor when the graphics chip refuses`() = runBlocking {
        var calls = 0
        every { anyConstructed<Engine>().createConversation(any()) } answers { if (calls++ == 0) throw refusal else mockk<Conversation>(relaxed = true) }
        runtime.initialize(request())
        assertNotNull(runtime.createSession(SessionRequest(2048)))
        verify(exactly = 2) { anyConstructed<Engine>().initialize() }
        // The first engine is given back, or both would be in memory.
        verify(exactly = 1) { anyConstructed<Engine>().close() }
    }

    @Test fun `it is tried once, and other problems are not covered up`() = runBlocking<Unit> {
        every { anyConstructed<Engine>().createConversation(any()) } throws refusal
        runtime.initialize(request())
        assertThrows(IllegalStateException::class.java) { runtime.createSession(SessionRequest(2048)) }
        verify(exactly = 2) { anyConstructed<Engine>().initialize() }

        every { anyConstructed<Engine>().createConversation(any()) } throws IllegalStateException("Out of memory")
        runtime.initialize(request())
        assertThrows(IllegalStateException::class.java) { runtime.createSession(SessionRequest(2048)) }
        verify(exactly = 3) { anyConstructed<Engine>().initialize() }
    }

    @Test fun `only the part that reads photos moves to the processor`() {
        val gpu = request()
        assertTrue(LitertLmRuntime.visionBackend(gpu, refused = false) is Backend.GPU)
        assertTrue(LitertLmRuntime.visionBackend(gpu, refused = true) is Backend.CPU)
        assertTrue(LitertLmRuntime.visionBackend(request(backend = BackendPreference.CPU), refused = false) is Backend.CPU)
        assertNull(LitertLmRuntime.visionBackend(request(vision = false), refused = true))
        assertEquals(BackendPreference.GPU, gpu.backend)
    }
}
