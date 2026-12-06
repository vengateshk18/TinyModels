package com.ai.tinymodels.feature.home

import org.junit.Assert.assertEquals
import org.junit.Test

class GaugeLevelTest {

    @Test
    fun `ram at 85 percent warns`() {
        assertEquals(
            GaugeLevel.WARN,
            GaugeLevelPolicy.of(85, GaugeDirection.HIGHER_IS_WORSE)
        )
    }

    @Test
    fun `ram at 95 percent is critical`() {
        assertEquals(
            GaugeLevel.CRITICAL,
            GaugeLevelPolicy.of(95, GaugeDirection.HIGHER_IS_WORSE)
        )
    }

    @Test
    fun `ram at 50 percent is ok`() {
        assertEquals(
            GaugeLevel.OK,
            GaugeLevelPolicy.of(50, GaugeDirection.HIGHER_IS_WORSE)
        )
    }

    @Test
    fun `battery at 15 percent warns`() {
        assertEquals(
            GaugeLevel.WARN,
            GaugeLevelPolicy.of(15, GaugeDirection.LOWER_IS_WORSE)
        )
    }

    @Test
    fun `battery at 5 percent is critical`() {
        assertEquals(
            GaugeLevel.CRITICAL,
            GaugeLevelPolicy.of(5, GaugeDirection.LOWER_IS_WORSE)
        )
    }

    @Test
    fun `battery at 50 percent is ok`() {
        assertEquals(
            GaugeLevel.OK,
            GaugeLevelPolicy.of(50, GaugeDirection.LOWER_IS_WORSE)
        )
    }
}
