package com.ai.tinymodels.core.inference.runtime

import org.junit.Assert.assertTrue
import org.junit.Test

class LitertSdkCompatibilityTest {
    @Test
    fun androidSdkCanInspectContextWithoutLoadingAnEngine() {
        val api = runCatching { Class.forName("com.google.ai.edge.litertlm.ModelInfo", false, javaClass.classLoader) }
            .getOrNull()
        assertTrue("The Android SDK must expose file-level context inspection", api?.methods?.any {
            it.name == "maxContextTokens" && it.parameterCount == 0
        } == true)
    }
}
