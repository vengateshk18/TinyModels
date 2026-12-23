package com.ai.tinymodels.core.inference.runtime

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** The LiteRT-LM engine abort (Play Console, nativeCreateEngine SIGABRT) must not repeat. */
class LitertLoadGuardWiringTest {
    private val source = File("src/main/java/com/ai/tinymodels/core/inference/runtime/LitertLmRuntime.kt").readText()

    @Test fun `every load is planned by the guard before choosing a context`() {
        val initialize = source.substringAfter("override suspend fun initialize").substringBefore("private fun inspectContext")
        val plan = initialize.indexOf(".plan(request)")
        assertTrue("initialize should ask the guard first", plan >= 0 && plan < initialize.indexOf("chooseContext("))
    }

    @Test fun `the native engine is created inside a guarded attempt`() {
        val install = source.substringAfter("private suspend fun installEngine").substringBefore("override fun createSession")
        assertTrue(Regex("""\.attempt\(request\)\s*\{\s*createEngine\(request\)\s*}""").containsMatchIn(install))
    }
}
