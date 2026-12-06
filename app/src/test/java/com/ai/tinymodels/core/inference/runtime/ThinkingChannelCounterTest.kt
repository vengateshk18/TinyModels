package com.ai.tinymodels.core.inference.runtime

import org.junit.Assert.assertEquals
import org.junit.Test

class ThinkingChannelCounterTest {

    @Test
    fun `growing snapshot counts only the new characters`() {
        assertEquals(4, ThinkingChannelCounter.uncountedChars(previousLength = 6, currentLength = 10))
    }

    @Test
    fun `repeated snapshot counts nothing`() {
        assertEquals(0, ThinkingChannelCounter.uncountedChars(previousLength = 10, currentLength = 10))
    }

    @Test
    fun `shrinking snapshot never counts negative characters`() {
        assertEquals(0, ThinkingChannelCounter.uncountedChars(previousLength = 10, currentLength = 4))
    }
}
