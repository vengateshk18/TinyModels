package com.ai.tinymodels.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CompactNumberTest {

    @Test
    fun `small numbers stay exact`() {
        assertEquals("0", CompactNumber.format(0))
        assertEquals("999", CompactNumber.format(999))
    }

    @Test
    fun `thousands become K`() {
        assertEquals("1K", CompactNumber.format(1_000))
        assertEquals("1.2K", CompactNumber.format(1_234))
        assertEquals("12.3K", CompactNumber.format(12_345))
        assertEquals("100K", CompactNumber.format(100_000))
    }

    @Test
    fun `millions become M`() {
        assertEquals("1.5M", CompactNumber.format(1_500_000))
        assertEquals("3.4M", CompactNumber.format(3_400_000))
    }

    @Test
    fun `billions become B`() {
        assertEquals("1B", CompactNumber.format(1_000_000_000))
        assertEquals("2.5B", CompactNumber.format(2_500_000_000))
    }

    @Test
    fun `values that round up to the next unit are promoted`() {
        assertEquals("1M", CompactNumber.format(999_999))
    }

    @Test
    fun `negative values clamp to zero`() {
        assertEquals("0", CompactNumber.format(-5))
    }
}
