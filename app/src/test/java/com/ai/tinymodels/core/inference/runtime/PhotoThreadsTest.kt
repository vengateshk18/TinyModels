package com.ai.tinymodels.core.inference.runtime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading a photo is nearly all of the wait before the first word, and its time halves with twice the cores. */
class PhotoThreadsTest {
    private val runtime = File("src/main/java/com/ai/tinymodels/core/inference/runtime/GgufRuntime.kt").readText()

    @Test fun photosUseTheFastCoresOfThePhone() {
        val call = runtime.substringAfter("engine.loadVlmProjector(").substringBefore(")\n")
        assertTrue(call, call.contains("threads = LlamaRuntime.threadsFor(Runtime.getRuntime().availableProcessors())"))
        assertEquals(4, LlamaRuntime.threadsFor(8))
    }
}
