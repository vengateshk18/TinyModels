package com.ai.tinymodels.core.inference.runtime

import org.junit.Assert.assertEquals
import org.junit.Test

class ThinkingChannelAccumulatorTest {

    @Test
    fun `first snapshot is kept`() {
        assertEquals("Step 1", ThinkingChannelAccumulator.next("", "Step 1"))
    }

    @Test
    fun `cumulative snapshot replaces the previous one`() {
        assertEquals(
            "Step 1: multiply",
            ThinkingChannelAccumulator.next("Step 1", "Step 1: multiply")
        )
    }

    @Test
    fun `empty snapshot does not wipe accumulated reasoning`() {
        assertEquals(
            "Step 1: multiply",
            ThinkingChannelAccumulator.next("Step 1: multiply", "")
        )
    }

    @Test
    fun `blank snapshot does not wipe accumulated reasoning`() {
        assertEquals(
            "Step 1: multiply",
            ThinkingChannelAccumulator.next("Step 1: multiply", "   \n")
        )
    }

    @Test
    fun `shorter snapshot does not truncate reasoning`() {
        assertEquals(
            "Step 1: multiply",
            ThinkingChannelAccumulator.next("Step 1: multiply", "Step 1")
        )
    }

    @Test
    fun `snapshot is trimmed`() {
        assertEquals("Step 1", ThinkingChannelAccumulator.next("", "  Step 1 \n"))
    }
}
