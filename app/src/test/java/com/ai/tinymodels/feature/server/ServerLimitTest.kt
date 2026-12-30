package com.ai.tinymodels.feature.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerLimitTest {
    @Test fun `without a limit the server never runs out of time`() {
        val clock = ServerClock(startedAt = 1_000, minutes = null)
        assertNull(clock.endsAt)
        assertFalse(clock.over(Long.MAX_VALUE))
        assertNull(clock.left(5_000))
        assertNull(clock.part(5_000))
        assertEquals(4_000, clock.ranFor(5_000))
    }

    @Test fun `a limit ends the session and shows how much is left`() {
        val clock = ServerClock(startedAt = 1_000, minutes = 30)
        assertEquals(1_801_000L, clock.endsAt)
        assertFalse(clock.over(1_800_999))
        assertTrue(clock.over(1_801_000))
        assertEquals(.5f, clock.part(901_000)!!, .001f)
        assertEquals(0L, clock.left(9_999_999))
    }

    @Test fun `a new limit counts from the moment it is chosen`() {
        val clock = ServerClock(startedAt = 0, minutes = 30).changed(now = 1_200_000, minutes = 60)
        assertEquals(1_200_000L + 3_600_000L, clock.endsAt)
        assertEquals("still knows how long it has run", 1_200_000L, clock.ranFor(1_200_000))
        assertEquals(1f, clock.part(1_200_000)!!, .001f)
        assertNull(clock.changed(1_300_000, null).endsAt)
    }

    @Test fun `only sensible limits are kept`() {
        assertNull(ServerLimit.clean(null))
        assertEquals(5, ServerLimit.clean(0))
        assertEquals(24 * 60, ServerLimit.clean(99_999))
        assertEquals(90, ServerLimit.clean(90))
        assertNull("the first choice is no limit", ServerLimit.CHOICES.first())
        assertTrue(ServerLimit.CHOICES.filterNotNull().all { ServerLimit.clean(it) == it })
    }
}
