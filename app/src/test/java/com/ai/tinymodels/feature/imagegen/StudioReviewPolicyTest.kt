package com.ai.tinymodels.feature.imagegen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioReviewPolicyTest {
    @Test fun sharingBlocksBothExclusiveImageActionsEvenBeforeDeviceChecks() {
        for (benchmark in listOf(false, true)) {
            assertEquals(StudioGenerateBlocker.ServerSharing, studioGenerateBlocker(
                busy = false, ready = false, fit = null, benchmark = benchmark,
                hasPrompt = false, validSeed = false, serverSharing = true,
            ))
        }
    }

    @Test fun backDuringStopOrSaveShowsStatusWithoutOfferingCancellation() {
        assertEquals(StudioBackAction.ShowStatus, studioBackAction(StudioPhase.CANCELLING))
        assertEquals(StudioBackAction.ShowStatus, studioBackAction(StudioPhase.SAVING))
        assertEquals(StudioBackAction.ConfirmStop, studioBackAction(StudioPhase.LOADING))
        assertEquals(StudioBackAction.ConfirmStop, studioBackAction(StudioPhase.GENERATING))
        assertEquals(StudioBackAction.Leave, studioBackAction(null))
    }

    @Test fun initialZeroDoesNotDescribeACompletedStep() {
        assertNull(studioCompletedSteps(0, 1))
        assertNull(studioCompletedSteps(3, 0))
        assertEquals(2, studioCompletedSteps(2, 8))
        assertEquals(8, studioCompletedSteps(9, 8))
    }

    @Test fun disabledGenerateAlwaysHasAnInlineReason() {
        assertEquals(StudioGenerateBlocker.CheckingDevice, blocker(fit = null))
        assertEquals(StudioGenerateBlocker.DeviceFit, blocker(fit = ImageModelFit.INSUFFICIENT_STORAGE))
        assertEquals(StudioGenerateBlocker.ModelMissing, blocker(ready = false))
        assertEquals(StudioGenerateBlocker.LocalWork, blocker(busy = true))
        assertEquals(StudioGenerateBlocker.PromptMissing, blocker(hasPrompt = false))
        assertEquals(StudioGenerateBlocker.InvalidSeed, blocker(validSeed = false))
        assertNull(blocker())
        assertNull(blocker(benchmark = true, hasPrompt = false, validSeed = false))
    }

    @Test fun allResultActionsWaitWhileSharingOrReusingTheRecipe() {
        for (state in listOf(
            studioResultActions(operationBusy = true, sharing = false, decoded = true),
            studioResultActions(operationBusy = false, sharing = true, decoded = true),
        )) {
            assertFalse(state.canUseRecipe)
            assertFalse(state.canUseArtwork)
        }
        assertTrue(studioResultActions(false, false, false).canUseRecipe)
        assertFalse(studioResultActions(false, false, false).canUseArtwork)
        assertTrue(studioResultActions(false, false, true).canUseArtwork)
    }

    private fun blocker(
        busy: Boolean = false,
        ready: Boolean = true,
        fit: ImageModelFit? = ImageModelFit.READY,
        benchmark: Boolean = false,
        hasPrompt: Boolean = true,
        validSeed: Boolean = true,
    ) = studioGenerateBlocker(busy, ready, fit, benchmark, hasPrompt, validSeed)
}
