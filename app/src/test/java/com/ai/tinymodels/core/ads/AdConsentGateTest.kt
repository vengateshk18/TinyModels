package com.ai.tinymodels.core.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdConsentGateTest {
    @Test
    fun `only a resumed qualifying placement starts an update and it starts once`() {
        val gate = AdConsentGate()

        assertEquals(null, gate.nextAction(eligible = false, resumed = true))
        assertEquals(null, gate.nextAction(eligible = true, resumed = false))
        assertEquals(AdConsentAction.Update, gate.nextAction(eligible = true, resumed = true))
        assertEquals(null, gate.nextAction(eligible = true, resumed = true))
    }

    @Test
    fun `ads stay blocked until a successful update permits requests`() {
        val gate = AdConsentGate()

        assertFalse(gate.state.value.canRequestAds)
        gate.nextAction(eligible = true, resumed = true)
        assertFalse(gate.state.value.canRequestAds)
        gate.infoUpdated(formRequired = false, canRequestAds = true)
        assertTrue(gate.state.value.canRequestAds)
    }

    @Test
    fun `required form waits for a resumed qualifying placement before it can appear`() {
        val gate = AdConsentGate()
        gate.nextAction(eligible = true, resumed = true)
        gate.infoUpdated(formRequired = true, canRequestAds = true)

        assertEquals(AdConsentAction.LoadForm, gate.nextAction(eligible = true, resumed = true))
        gate.formLoaded()
        assertEquals(null, gate.nextAction(eligible = false, resumed = true))
        assertEquals(null, gate.nextAction(eligible = true, resumed = false))
        assertFalse(gate.state.value.canRequestAds)
        assertEquals(AdConsentAction.ShowForm, gate.nextAction(eligible = true, resumed = true))
        assertFalse(gate.state.value.canRequestAds)
        gate.formFinished(canRequestAds = true)
        assertTrue(gate.state.value.canRequestAds)
    }

    @Test
    fun `an unrecoverable error leaves ads blocked for the session`() {
        val gate = AdConsentGate()
        assertEquals(AdConsentAction.Update, gate.nextAction(eligible = true, resumed = true))

        gate.failed()

        assertFalse(gate.state.value.canRequestAds)
        assertEquals(null, gate.nextAction(eligible = true, resumed = true))
    }

    @Test
    fun `privacy choices before the first placement do not skip the activity update`() {
        val gate = AdConsentGate()

        assertTrue(gate.beginPrivacyOptions())
        gate.formFinished(canRequestAds = true)

        assertFalse(gate.state.value.canRequestAds)
        assertEquals(AdConsentAction.Update, gate.nextAction(eligible = true, resumed = true))
    }

    @Test
    fun `opening privacy choices blocks ads until UMP allows requests again`() {
        val gate = AdConsentGate()
        gate.nextAction(eligible = true, resumed = true)
        gate.infoUpdated(formRequired = false, canRequestAds = true)

        assertTrue(gate.beginPrivacyOptions())
        assertFalse(gate.state.value.canRequestAds)
        assertFalse(gate.beginPrivacyOptions())
        gate.formFinished(canRequestAds = false)
        assertFalse(gate.state.value.canRequestAds)

        assertTrue(gate.beginPrivacyOptions())
        gate.formFinished(canRequestAds = true)
        assertTrue(gate.state.value.canRequestAds)
    }

    @Test
    fun `SDK approval can be reused during refresh but a required form overrides it`() {
        val gate = AdConsentGate()
        gate.nextAction(true, true)
        gate.previousSession(canRequestAds = true)
        assertTrue(gate.state.value.canRequestAds)
        assertEquals(null, gate.nextAction(true, true))
        gate.infoUpdated(formRequired = true, canRequestAds = true)
        assertFalse(gate.state.value.canRequestAds)
        gate.previousSession(canRequestAds = true) // Late snapshot must not override a fresh response.
        assertFalse(gate.state.value.canRequestAds)
        assertEquals(AdConsentAction.LoadForm, gate.nextAction(true, true))
    }

    @Test
    fun `a transient update error retains only SDK-approved consent through a single retry`() {
        val gate = AdConsentGate()
        gate.nextAction(true, true)
        assertEquals(30_000L, gate.updateFailed(canRequestAds = true, transient = true))
        assertTrue(gate.state.value.canRequestAds)
        assertEquals(null, gate.nextAction(true, true))
        gate.retryDue()
        assertEquals(null, gate.nextAction(false, true))
        assertEquals(null, gate.nextAction(true, false))
        assertEquals(AdConsentAction.Update, gate.nextAction(true, true))
        assertEquals(null, gate.nextAction(true, true))
        assertTrue(gate.state.value.canRequestAds)
        gate.infoUpdated(formRequired = false, canRequestAds = false)
        assertFalse(gate.state.value.canRequestAds)
    }

    @Test
    fun `missing permission stays blocked and retry budget is bounded`() {
        val gate = AdConsentGate()
        for (expected in listOf(30_000L, 120_000L, null)) {
            assertEquals(AdConsentAction.Update, gate.nextAction(true, true))
            assertEquals(expected, gate.updateFailed(canRequestAds = false, transient = true))
            assertFalse(gate.state.value.canRequestAds)
            assertEquals(null, gate.nextAction(true, true))
            gate.retryDue()
        }
        assertEquals(null, gate.nextAction(true, true))
    }

    @Test
    fun `publisher misconfiguration fails closed even when an old permission existed`() {
        val gate = AdConsentGate()
        gate.nextAction(true, true)
        gate.previousSession(true)
        assertEquals(null, gate.updateFailed(canRequestAds = true, transient = false))
        assertFalse(gate.state.value.canRequestAds)
        gate.retryDue()
        assertEquals(null, gate.nextAction(true, true))
    }

    @Test
    fun `a pending retry cannot undo privacy choices`() {
        val gate = AdConsentGate()
        gate.nextAction(true, true)
        gate.updateFailed(canRequestAds = true, transient = true)
        assertTrue(gate.beginPrivacyOptions())
        assertFalse(gate.state.value.canRequestAds)
        gate.formFinished(canRequestAds = false)
        gate.retryDue()
        assertFalse(gate.state.value.canRequestAds)
        assertEquals(AdConsentAction.Update, gate.nextAction(true, true))
        assertFalse(gate.state.value.canRequestAds)
    }

    @Test
    fun `a retry due during privacy choices still requires a refresh after dismissal`() {
        val gate = AdConsentGate()
        gate.nextAction(true, true)
        gate.updateFailed(canRequestAds = true, transient = true)
        assertTrue(gate.beginPrivacyOptions())
        gate.retryDue()
        assertEquals(null, gate.nextAction(true, true))
        gate.formFinished(canRequestAds = true)
        assertFalse(gate.state.value.canRequestAds)
        assertEquals(AdConsentAction.Update, gate.nextAction(true, true))
        gate.infoUpdated(formRequired = true, canRequestAds = false)
        assertFalse(gate.state.value.canRequestAds)
    }

    @Test fun `new choices invalidate old ad callbacks even if requests are still permitted`() {
        val gate = AdConsentGate()
        gate.nextAction(true, true)
        gate.infoUpdated(formRequired = false, canRequestAds = true)
        val old = gate.generation.value
        assertTrue(gate.isCurrent(old))
        gate.beginPrivacyOptions()
        assertFalse(gate.isCurrent(old))
        gate.formFinished(canRequestAds = true)
        assertFalse(gate.isCurrent(old))
        assertTrue(gate.isCurrent(gate.generation.value))
    }

    @Test fun `lost SDK permission invalidates pending callbacks across retries`() {
        val gate = AdConsentGate()
        gate.nextAction(true, true)
        gate.previousSession(true)
        val token = gate.generation.value
        gate.updateFailed(canRequestAds = false, transient = true)
        assertFalse(gate.isCurrent(token))
        gate.retryDue()
        gate.nextAction(true, true)
        gate.infoUpdated(formRequired = false, canRequestAds = true)
        assertFalse(gate.isCurrent(token))
    }
}
