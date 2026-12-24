package com.ai.tinymodels.feature.imagegen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioFlowTest {
    @Test fun `the studio opens on the model hub unless the user came to create`() {
        assertEquals(StudioPage.Hub, studioStartPage(hasInstalledModel = true, modelsOnly = false, wantsCreate = false, running = false))
        assertEquals(StudioPage.Create, studioStartPage(hasInstalledModel = true, modelsOnly = false, wantsCreate = true, running = false))
        // Nothing to create with yet, so even a direct link lands on the hub.
        assertEquals(StudioPage.Hub, studioStartPage(hasInstalledModel = false, modelsOnly = false, wantsCreate = true, running = false))
        assertEquals(StudioPage.Hub, studioStartPage(hasInstalledModel = true, modelsOnly = true, wantsCreate = true, running = false))
    }

    @Test fun `a running render always shows its progress`() {
        assertEquals(StudioPage.Create, studioStartPage(hasInstalledModel = true, modelsOnly = true, wantsCreate = false, running = true))
        assertEquals(StudioPage.Create, studioStartPage(hasInstalledModel = false, modelsOnly = false, wantsCreate = false, running = true))
    }

    @Test fun `back from create returns to the hub and back from the hub leaves`() {
        assertEquals(StudioBackStep.ToHub, studioBackStep(StudioPage.Create, phase = null))
        assertEquals(StudioBackStep.Leave, studioBackStep(StudioPage.Hub, phase = null))
    }

    @Test fun `back while rendering never silently leaves`() {
        for (page in StudioPage.entries) {
            assertEquals(StudioBackStep.ConfirmStop, studioBackStep(page, StudioPhase.LOADING))
            assertEquals(StudioBackStep.ConfirmStop, studioBackStep(page, StudioPhase.GENERATING))
            assertEquals(StudioBackStep.ShowStatus, studioBackStep(page, StudioPhase.SAVING))
            assertEquals(StudioBackStep.ShowStatus, studioBackStep(page, StudioPhase.CANCELLING))
        }
    }

    @Test fun `loading and finishing phases say exactly what is happening`() {
        val loading = (0..5).map { studioWaitMessage(StudioPhase.LOADING, null, it) }.toSet()
        assertEquals(setOf(StudioWait.WakingUp, StudioWait.LoadingMemory), loading)
        assertEquals(StudioWait.Saving, studioWaitMessage(StudioPhase.SAVING, 1f, 3))
        assertEquals(StudioWait.Stopping, studioWaitMessage(StudioPhase.CANCELLING, .5f, 3))
    }

    @Test fun `drawing messages rotate and only promise the end near the end`() {
        val early = (0..8).map { studioWaitMessage(StudioPhase.GENERATING, null, it) }
        assertTrue(early.toSet().size > 1)
        assertTrue(StudioWait.AlmostThere !in early)
        val middle = (0..8).map { studioWaitMessage(StudioPhase.GENERATING, .5f, it) }
        assertTrue(StudioWait.AlmostThere !in middle)
        assertTrue(middle.toSet().size > 1)
        assertEquals(StudioWait.AlmostThere, studioWaitMessage(StudioPhase.GENERATING, .8f, 4))
        assertEquals(StudioWait.AlmostThere, studioWaitMessage(StudioPhase.GENERATING, 1f, 0))
    }

    @Test fun `negative ticks never crash the rotation`() {
        studioWaitMessage(StudioPhase.GENERATING, null, -7)
        studioWaitMessage(StudioPhase.LOADING, null, Int.MIN_VALUE)
    }
}
