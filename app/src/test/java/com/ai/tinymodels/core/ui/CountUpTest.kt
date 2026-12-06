package com.ai.tinymodels.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CountUpTest {

    @Test
    fun `starts at zero and ends at the target`() {
        assertEquals(0L, CountUp.valueAt(0f, 1234))
        assertEquals(1234L, CountUp.valueAt(1f, 1234))
    }

    @Test
    fun `progress is clamped`() {
        assertEquals(0L, CountUp.valueAt(-1f, 100))
        assertEquals(100L, CountUp.valueAt(2f, 100))
    }

    @Test
    fun `halfway is half the target`() {
        assertEquals(50L, CountUp.valueAt(0.5f, 100))
    }
}
