package com.ai.tinymodels.core.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RewardAdSlotTest {
    private var time = 0L
    private val slot = RewardAdSlot<String> { time }
    private val requests = mutableListOf<Pair<(String) -> Unit, () -> Unit>>()
    private fun fill() = slot.fill { loaded, failed -> requests += loaded to failed }

    @Test fun `a button that comes back every turn asks for one ad only`() {
        repeat(5) { fill() }
        requests.single().first("ad")
        repeat(5) { fill() }
        assertEquals(1, requests.size)
        assertEquals("ad", slot.take())
        assertNull("shown once", slot.take())
        fill()
        assertEquals("the next one is loaded after it was used", 2, requests.size)
    }

    @Test fun `a failure can be tried again`() {
        fill(); requests[0].second()
        assertEquals(SlotStage.FAILED, slot.stage)
        fill(); requests[1].first("second")
        assertEquals("second", slot.take())
    }

    @Test fun `an old ad is replaced`() {
        fill(); requests[0].first("old")
        time = 60 * 60 * 1_000L
        fill()
        assertEquals(2, requests.size)
        requests[1].first("new")
        assertEquals("new", slot.take())
    }

    @Test fun `an ad that arrives after the privacy choice changed is not kept`() {
        fill(); slot.clear(); requests[0].first("late")
        assertNull(slot.take())
        assertEquals(SlotStage.EMPTY, slot.stage)
    }
}
