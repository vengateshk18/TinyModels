package com.ai.tinymodels.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which model formats the app offers for browsing.
 *
 * `.task` (MediaPipe) was removed from the build: it shipped a ~25 MB native
 * inference engine while the catalog had no usable `.task` models. Pin the
 * removal here so a stray filter cannot bring the chip back by accident.
 */
class ModelFilterTest {

    @Test
    fun `mediapipe is no longer offered as a filter`() {
        assertTrue(ModelFilter.entries.none { it.format == ModelFormat.TASK })
    }

    @Test
    fun `the format filters cover the runnable formats`() {
        assertEquals(
            setOf(null, ModelFormat.LITERTLM, ModelFormat.GGUF, ModelFormat.TFLITE),
            ModelFilter.entries.map { it.format }.toSet()
        )
    }

    @Test
    fun `the all filter has no format`() {
        assertNull(ModelFilter.ALL.format)
    }
}
