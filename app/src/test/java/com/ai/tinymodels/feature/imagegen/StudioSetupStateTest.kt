package com.ai.tinymodels.feature.imagegen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StudioSetupStateTest {
    @Test fun `pending transfer leaves current model selected until that model is verified`() {
        val selection = StudioModelSelection("a", "b")
        assertEquals(selection, selection.afterInstall(listOf("a", "c")))
    }

    @Test fun `verified model selected even if another model was in use before download`() {
        assertEquals(StudioModelSelection("b"), StudioModelSelection("a", "b").afterInstall(listOf("a", "b")))
    }

    @Test fun `explicit model choice cancels a pending selection without cancelling its transfer`() {
        val selection = StudioModelSelection("a", "b").choose("c")
        assertEquals("c", selection.currentId)
        assertNull(selection.pendingId)
    }

    @Test fun `transfer byte count is always valid and zero total stays indeterminate`() {
        assertNull(StudioTransferBytes(9, 0).fraction)
        assertEquals(0.0f, StudioTransferBytes(-1, 100).fraction!!, 0.001f)
        assertEquals(1.0f, StudioTransferBytes(200, 100).fraction!!, 0.001f)
    }
}
