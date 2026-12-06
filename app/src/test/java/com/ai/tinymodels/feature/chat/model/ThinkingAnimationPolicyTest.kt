package com.ai.tinymodels.feature.chat.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ThinkingAnimationPolicyTest {

    @Test
    fun `frame maps progress to pulsing scale and alpha`() {
        val rest = ThinkingAnimationPolicy.frame(0f)
        val expanded = ThinkingAnimationPolicy.frame(1f)
        val midpoint = ThinkingAnimationPolicy.frame(0.5f)

        assertEquals(0.88f, rest.scale, 0.0001f)
        assertEquals(0.55f, rest.alpha, 0.0001f)
        assertEquals(1.12f, expanded.scale, 0.0001f)
        assertEquals(1.0f, expanded.alpha, 0.0001f)
        assertEquals(1.0f, midpoint.scale, 0.0001f)
        assertEquals(0.775f, midpoint.alpha, 0.0001f)
    }

    @Test
    fun `frame clamps progress outside animation range`() {
        assertEquals(ThinkingAnimationPolicy.frame(0f), ThinkingAnimationPolicy.frame(-0.4f))
        assertEquals(ThinkingAnimationPolicy.frame(1f), ThinkingAnimationPolicy.frame(1.4f))
    }
}
