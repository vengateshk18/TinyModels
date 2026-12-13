package com.ai.tinymodels.feature.applock

import org.junit.Assert.*
import org.junit.Test

class PinEntryTest {
    private fun PinEntry.type(keys: String) = keys.fold(this) { state, c -> state.digit(c) }

    @Test fun newPinNeedsMatchingConfirmationBeforeHint() {
        val first = PinEntry(PinStep.Create).type("0123")
        assertEquals(PinStep.Confirm, first.step)
        assertEquals("", first.digits)
        val mismatch = first.type("0124")
        assertEquals(PinStep.Confirm, mismatch.step)
        assertTrue(mismatch.mismatch)
        assertEquals("", mismatch.digits)
        val confirmed = mismatch.type("0123")
        assertEquals(PinStep.Hint, confirmed.step)
        assertEquals("0123", confirmed.original)
        assertFalse(confirmed.mismatch)
        assertEquals(confirmed, confirmed.digit('4'))
    }

    @Test fun keypadRejectsUnexpectedInputAndPreservesLeadingZeroes() {
        val partial = PinEntry(PinStep.Enter).type("0٠a9")
        assertEquals("09", partial.digits)
        assertFalse(partial.ready)
        assertEquals("", partial.erase().erase().erase().digits)
        val full = partial.type("001")
        assertTrue(full.ready)
        assertEquals("0900", full.digits)
        assertFalse(full.toString().contains("0900"))
    }

    @Test fun hintCannotDiscloseThePin() {
        val confirmed = PinEntry(PinStep.Create).type("01230123")
        assertTrue(confirmed.acceptsHint(""))
        assertTrue(confirmed.acceptsHint("My first train"))
        assertFalse(confirmed.acceptsHint("0-1 2.3"))
        assertFalse(confirmed.acceptsHint("٠١٢٣"))
        assertFalse(confirmed.acceptsHint("x".repeat(101)))
    }

    @Test fun hintAndCountdownRespectAttemptsAndRoundUp() {
        assertFalse(canRequestHint(1, true))
        assertFalse(canRequestHint(2, false))
        assertTrue(canRequestHint(2, true))
        assertTrue(canRequestHint(4, true))
        assertEquals(0L, secondsLeft(-1L))
        assertEquals(1L, secondsLeft(1000L))
        assertEquals(2L, secondsLeft(1001L))
    }

    @Test fun cooldownShowsMinutesAndPaddedSeconds() {
        assertEquals("30:00", cooldownText(1800L))
        assertEquals("01:05", cooldownText(65L))
        assertEquals("00:09", cooldownText(9L))
    }

    @Test fun disablingCannotAcceptDigitsUntilRequested() {
        val prompt = PinEntry(PinStep.DisablePrompt)
        assertEquals(prompt, prompt.type("1234"))
        assertTrue(prompt.requestDisable().type("1234").ready)
        assertEquals(PinStep.Create, PinEntry(PinStep.Create).requestDisable().step)
    }

    @Test fun setupMustBeginWithAnExplicitCallToAction() {
        val intro = PinEntry(PinStep.Intro)
        assertEquals(intro, intro.type("1234"))
        assertEquals(PinStep.Create, intro.startSetup().step)
        assertEquals(PinStep.Enter, PinEntry(PinStep.Enter).startSetup().step)
        assertNull(intro.setupIndex)
        assertEquals(0, intro.startSetup().setupIndex)
        assertEquals(1, intro.startSetup().type("1234").setupIndex)
        assertEquals(2, intro.startSetup().type("12341234").setupIndex)
    }

    @Test fun portraitAndLandscapeHaveDifferentKeypadLayouts() {
        assertFalse(PinLayout(360, 735, 1f).split)
        assertFalse(PinLayout(360, 735, 1f).compact)
        assertTrue(PinLayout(320, 568, 1f).compact)
        assertTrue(PinLayout(360, 735, 1.5f).compact)
        assertTrue(PinLayout(780, 330, 1f).split)
        assertTrue(PinLayout(780, 330, 1f).compact)
        assertTrue(PinLayout(964, 800, 1f).split)
        assertFalse(PinLayout(700, 950, 1f).split)
        assertFalse(PinLayout(370, 250, 1f).split)
    }

    @Test fun countdownRingUsesTheCorrectTenOrThirtyMinuteScale() {
        assertEquals(1f, cooldownProgress(5, 600_000), 0f)
        assertEquals(0.5f, cooldownProgress(5, 300_000), 0f)
        assertEquals(0.5f, cooldownProgress(10, 900_000), 0f)
        assertEquals(0.5f, cooldownProgress(15, 900_000), 0f)
        assertEquals(1f, cooldownProgress(5, 700_000), 0f)
        assertEquals(0f, cooldownProgress(10, -1), 0f)
    }
}
