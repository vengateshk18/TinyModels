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
    fun `an update failure leaves ads blocked for the session`() {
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
}
