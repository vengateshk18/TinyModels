package com.ai.tinymodels.core.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeAdRulesTest {
    @Test fun `request only on eligible resumed online screens with consent`() {
        assertTrue(nativeRequestAllowed(eligible = true, online = true, resumed = true, consent = true))
        assertFalse(nativeRequestAllowed(false, true, true, true))
        assertFalse(nativeRequestAllowed(true, false, true, true))
        assertFalse(nativeRequestAllowed(true, true, false, true))
        assertFalse(nativeRequestAllowed(true, true, true, false))
    }

    @Test fun `a mounted creative survives repeated resumes and is released once on disposal`() {
        val released = mutableListOf<String>()
        val lease = NativeAdLease<String> { released.add(it) }
        assertTrue(lease.resumeAndClaimRequest())
        lease.received("ad", resumed = true)
        repeat(3) {
            assertFalse(lease.resumeAndClaimRequest())
            assertEquals("ad", lease.creative.value)
            assertTrue(released.isEmpty())
        }
        lease.close()
        lease.close()
        assertEquals(null, lease.creative.value)
        assertEquals(listOf("ad"), released)
        assertFalse(lease.resumeAndClaimRequest())
    }

    @Test fun `a completion while paused waits without reloading or mounting`() {
        val released = mutableListOf<String>()
        val lease = NativeAdLease<String> { released.add(it) }
        assertTrue(lease.resumeAndClaimRequest())
        lease.received("pending", resumed = false)
        assertEquals(null, lease.creative.value)
        assertFalse(lease.resumeAndClaimRequest())
        assertEquals("pending", lease.creative.value)
        assertTrue(released.isEmpty())
    }

    @Test fun `revocation destroys pending and late creatives without rendering them`() {
        val released = mutableListOf<String>()
        val lease = NativeAdLease<String> { released.add(it) }
        lease.resumeAndClaimRequest()
        lease.received("pending", resumed = false)
        lease.close()
        lease.received("late", resumed = true)
        assertFalse(lease.resumeAndClaimRequest())
        assertEquals(null, lease.creative.value)
        assertEquals(listOf("pending", "late"), released)
    }

    @Test fun `only an expired ad is replaced on resume`() {
        val released = mutableListOf<String>()
        var elapsed = 100L
        val lease = NativeAdLease<String>({ elapsed }) { released.add(it) }
        assertTrue(lease.resumeAndClaimRequest())
        lease.received("old", resumed = true)
        elapsed += 3_599_999
        assertFalse(lease.resumeAndClaimRequest())
        assertTrue(released.isEmpty())
        elapsed++
        assertTrue(lease.resumeAndClaimRequest())
        assertEquals(listOf("old"), released)
        assertEquals(null, lease.creative.value)
        assertFalse(lease.resumeAndClaimRequest())
        lease.received("new", resumed = true)
        assertEquals("new", lease.creative.value)
    }

    @Test fun roomIsKeptUntilAnAdComesOrNoneWill() {
        val filled = NativeAdLease<String>({ 0L }) {}
        assertTrue(filled.awaited.value)
        filled.received("ad", resumed = true)
        assertFalse(filled.awaited.value)
        val empty = NativeAdLease<String>({ 0L }) {}
        empty.failed()
        assertFalse(empty.awaited.value)
    }
}
