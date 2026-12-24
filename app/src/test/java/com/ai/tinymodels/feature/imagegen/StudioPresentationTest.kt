package com.ai.tinymodels.feature.imagegen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioPresentationTest {
    @Test fun `motion off stops frame work in every phase`() {
        StudioMotionStage.entries.forEach {
            assertNull(studioCycleMillis(it, 0f, benchmark = false))
        }
    }

    @Test fun `native benchmark never runs decorative frame work`() {
        assertNull(studioCycleMillis(StudioMotionStage.Drawing, 1f, benchmark = true))
    }

    @Test fun `motion is gentle when drafting and falls still once settling`() {
        val drafting = studioCycleMillis(StudioMotionStage.Editing, 1f, benchmark = false)!!
        val drawing = studioCycleMillis(StudioMotionStage.Drawing, 1f, benchmark = false)!!
        assertTrue(drafting > drawing)
        assertEquals(drawing * 2, studioCycleMillis(StudioMotionStage.Drawing, 2f, benchmark = false))
        assertNull(studioCycleMillis(StudioMotionStage.Still, 1f, benchmark = false))
    }

    @Test fun `zero and indeterminate progress never present a completed single step`() {
        assertEquals(0f, studioProgressFraction(0, 1)!!, 0f)
        assertNull(studioProgressFraction(0, 0))
    }

    @Test fun `drawing follows measured completed steps`() {
        assertEquals(.25f, studioProgressFraction(2, 8)!!, 0f)
        assertEquals(1f, studioProgressFraction(8, 8)!!, 0f)
        assertEquals(0f, studioProgressFraction(-1, 8)!!, 0f)
        assertEquals(1f, studioProgressFraction(Int.MAX_VALUE, 8)!!, 0f)
    }

    @Test fun `progress keeps moving until the first step really completes`() {
        // Loading, text encoding and the first denoise step report nothing measurable yet.
        assertNull(studioShownProgress(generating = false, completed = 0, total = 8))
        assertNull(studioShownProgress(generating = true, completed = 0, total = 8))
        // A one-step model never reports a partial step, so it spins until the image is done.
        assertNull(studioShownProgress(generating = true, completed = 0, total = 1))
        assertNull(studioShownProgress(generating = true, completed = 3, total = 0))
        assertNull(studioShownProgress(generating = false, completed = 8, total = 8))
    }

    @Test fun `progress follows completed steps once there are some`() {
        assertEquals(.25f, studioShownProgress(generating = true, completed = 2, total = 8)!!, 0f)
        assertEquals(1f, studioShownProgress(generating = true, completed = 1, total = 1)!!, 0f)
        assertEquals(1f, studioShownProgress(generating = true, completed = 99, total = 8)!!, 0f)
    }
}
