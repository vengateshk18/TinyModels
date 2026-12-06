package com.ai.tinymodels.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CapabilityMotionTest {

    @Test
    fun `capability glow breathes and joins smoothly when the orbit repeats`() {
        val start = capabilityPulse(0f)
        val brightest = capabilityPulse(0.25f)
        val dimmest = capabilityPulse(0.75f)
        val repeat = capabilityPulse(1f)

        assertTrue("The halo should brighten and dim during the orbit", brightest - dimmest >= 0.75f)
        assertTrue("The halo intensity must stay in range", dimmest >= 0f && brightest <= 1f)
        assertEquals("The halo should not jump at the loop boundary", start, repeat, 0.0001f)
    }
}
