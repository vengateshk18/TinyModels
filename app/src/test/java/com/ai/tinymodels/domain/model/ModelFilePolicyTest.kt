package com.ai.tinymodels.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which model containers this build can actually run.
 *
 * MediaPipe (`.task`) and TFLite (`.tflite`) runtimes were removed, so those
 * files must be blocked at the download and import boundaries instead of
 * failing later with a native error.
 */
class ModelFilePolicyTest {

    @Test
    fun `litertlm and gguf files are runnable`() {
        assertTrue(ModelFilePolicy.isRunnable("model.litertlm"))
        assertTrue(ModelFilePolicy.isRunnable("model.gguf"))
    }

    @Test
    fun `task and tflite files are not runnable`() {
        assertFalse(ModelFilePolicy.isRunnable("model.task"))
        assertFalse(ModelFilePolicy.isRunnable("model.tflite"))
    }

    @Test
    fun `task and tflite files are reported as known unsupported`() {
        assertTrue(ModelFilePolicy.isKnownUnsupported("model.task"))
        assertTrue(ModelFilePolicy.isKnownUnsupported("model.tflite"))
    }

    @Test
    fun `runnable files are not reported as unsupported`() {
        assertFalse(ModelFilePolicy.isKnownUnsupported("model.litertlm"))
        assertFalse(ModelFilePolicy.isKnownUnsupported("model.gguf"))
    }

    @Test
    fun `extension matching ignores case`() {
        assertTrue(ModelFilePolicy.isRunnable("MODEL.LITERTLM"))
        assertTrue(ModelFilePolicy.isKnownUnsupported("MODEL.TASK"))
    }

    @Test
    fun `unrelated files are neither runnable nor known unsupported`() {
        assertFalse(ModelFilePolicy.isRunnable("README.md"))
        assertFalse(ModelFilePolicy.isKnownUnsupported("README.md"))
    }
}
