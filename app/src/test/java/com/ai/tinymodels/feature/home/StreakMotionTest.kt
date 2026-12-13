package com.ai.tinymodels.feature.home

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreakMotionTest {

    @Test
    fun `streak flame breathes within a subtle range and loops seamlessly`() {
        val start = streakPulse(0f)
        val peak = streakPulse(0.25f)
        val trough = streakPulse(0.75f)
        val repeat = streakPulse(1f)

        assertTrue("The flame should visibly grow and shrink", peak - trough >= 0.12f)
        assertTrue("The scale must stay subtle", trough >= 0.9f && peak <= 1.1f)
        assertEquals("The flame should not jump at the loop boundary", start, repeat, 0.0001f)
    }

    @Test
    fun `streak sway is centered, subtle, and loops seamlessly`() {
        assertEquals("The flame starts upright", 0f, streakSway(0f), 0.0001f)
        assertEquals("The flame ends upright", 0f, streakSway(1f), 0.0001f)

        val samples = (0..100).map { streakSway(it / 100f) }
        val maxSway = samples.maxOf { abs(it) }
        assertTrue("Sway must stay subtle", maxSway in 1f..5f)
        assertTrue("The flame should sway both ways", samples.any { it < -1f } && samples.any { it > 1f })
    }

    @Test
    fun `flame tip flickers unevenly over a full loop`() {
        val firstFlicker = streakSway(0.125f)
        val secondFlicker = streakSway(0.625f)

        assertTrue("Each flicker should have a different reach", abs(firstFlicker - secondFlicker) > 0.5f)
    }
}
