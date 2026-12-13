package com.ai.tinymodels.core.ads

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeAdRulesTest {
    @Test fun `collections need content after card three`() {
        assertFalse(collectionAdEligible(3))
        assertTrue(collectionAdEligible(4))
    }

    @Test fun `request only on eligible resumed online screens with consent`() {
        assertTrue(nativeRequestAllowed(eligible = true, online = true, resumed = true, consent = true))
        assertFalse(nativeRequestAllowed(false, true, true, true))
        assertFalse(nativeRequestAllowed(true, false, true, true))
        assertFalse(nativeRequestAllowed(true, true, false, true))
        assertFalse(nativeRequestAllowed(true, true, true, false))
    }
}
