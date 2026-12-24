package com.ai.tinymodels.core.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RewardOfferTest {
    private var grants = 0
    private val offer = RewardOffer<String> { grants++ }

    @Test fun `the ad is offered once it has loaded and can be taken once`() {
        assertEquals(RewardStage.Loading, offer.stage)
        assertNull(offer.take())
        offer.loaded("ad")
        assertEquals(RewardStage.Ready, offer.stage)
        assertEquals("ad", offer.take())
        assertEquals(RewardStage.Showing, offer.stage)
        assertNull(offer.take())
    }

    @Test fun `a failed load says no ad is available`() {
        offer.failed()
        assertEquals(RewardStage.Unavailable, offer.stage)
        offer.loaded("late")
        assertNull(offer.take())
    }

    @Test fun `losing the connection drops a ready ad but never one on screen`() {
        offer.loaded("ad")
        offer.failed()
        assertEquals(RewardStage.Unavailable, offer.stage)
        assertNull(offer.take())

        val showing = RewardOffer<String> { grants++ }
        showing.loaded("ad")
        showing.take()
        showing.failed()
        assertEquals(RewardStage.Showing, showing.stage)
        showing.showFailed()
        assertEquals(RewardStage.Unavailable, showing.stage)
        assertEquals(0, grants)
    }

    @Test fun `the reward is given exactly once and only when earned`() {
        offer.loaded("ad")
        offer.take()
        assertEquals(0, grants)
        offer.earned()
        offer.earned()
        assertEquals(1, grants)
    }

    @Test fun `closing the dialog drops a loaded ad but keeps an earned reward`() {
        offer.loaded("ad")
        offer.take()
        offer.close()
        offer.earned()
        assertEquals(1, grants)

        val unused = RewardOffer<String> { grants++ }
        unused.close()
        unused.loaded("ad")
        assertNull(unused.take())
    }
}
