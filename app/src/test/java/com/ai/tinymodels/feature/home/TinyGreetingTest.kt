package com.ai.tinymodels.feature.home

import com.ai.tinymodels.domain.tiny.TinyLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TinyGreetingTest {
    @Test fun `what Tiny says changes by itself unless the phone needs care`() {
        assertFalse(changesByItself(TinyLine.HOT))
        assertFalse(changesByItself(TinyLine.LOW_BATTERY))
        assertTrue(changesByItself(TinyLine.MORNING))
        assertTrue(changesByItself(TinyLine.DOCUMENT))
    }

    @Test fun `the dots travel once around and end where they began`() {
        val start = orbitDots(0f)
        assertEquals(4, start.size)
        for ((from, to) in start.zip(orbitDots(1f))) {
            assertEquals(from.x, to.x, .001f)
            assertEquals(from.y, to.y, .001f)
        }
        for ((from, half) in start.zip(orbitDots(.5f))) {
            assertNotEquals(from, half)
            assertEquals("opposite side", -from.x, half.x, .001f)
        }
    }

    @Test fun `the ring sways gently and without a jump`() {
        assertEquals(orbitTilt(0f), orbitTilt(1f), .001f)
        val tilts = (0..100).map { orbitTilt(it / 100f) }
        assertTrue(tilts.max() - tilts.min() in 6f..20f)
        assertTrue(tilts.zipWithNext().all { (a, b) -> kotlin.math.abs(a - b) < 1f })
    }
}
