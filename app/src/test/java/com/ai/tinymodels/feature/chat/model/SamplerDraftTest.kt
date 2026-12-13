package com.ai.tinymodels.feature.chat.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SamplerDraftTest {
    @Test
    fun `saving only thinking or moving a slider back preserves exact sampler values`() {
        for (original in listOf(0.7, 0.95, 0.33333333, 0.0, 2.0)) {
            assertEquals(original, samplerValue(original, original.toFloat()), 0.0)
        }
    }

    @Test
    fun `a real slider change still applies`() {
        assertEquals(0.5, samplerValue(0.7, 0.5f), 0.0)
        assertEquals(1.0, samplerValue(0.95, 1.0f), 0.0)
    }
}
