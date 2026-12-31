package com.ai.tinymodels.feature.chat.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptEditTest {
    private val edit = PromptEdit("q1", "What is this?", PromptFiles("photo.jpg", listOf("a")), laterMessages = listOf("a1"))

    @Test fun `nothing to ask until something changed`() {
        assertFalse(edit.canAsk("What is this?", vision = true))
        assertFalse(edit.canAsk("  What is this? ", vision = true))
        assertTrue(edit.canAsk("What is that?", vision = true))
    }

    @Test fun `changing only the files is a change`() {
        assertTrue(edit.copy(files = PromptFiles("photo.jpg", listOf("a", "b"))).canAsk(edit.text, vision = true))
        assertTrue(edit.copy(files = PromptFiles(null, listOf("a"))).canAsk(edit.text, vision = false))
    }

    @Test fun `words may be missing only while a file is attached`() {
        assertTrue(edit.canAsk("", vision = true))
        assertFalse(edit.copy(files = PromptFiles()).canAsk(" ", vision = true))
    }

    @Test fun `a photo needs a model that can see`() = assertFalse(edit.canAsk("New words", vision = false))

    @Test fun `there is a choice only when messages would be deleted`() {
        assertTrue(edit.offersChoice)
        val last = edit.copy(laterMessages = emptyList())
        assertFalse(last.offersChoice)
        assertEquals("nothing is lost, so it is asked again here", emptyList<String>(), last.confirmed(replace = false))
        assertEquals(null, edit.confirmed(replace = false))
        assertEquals(listOf("a1"), edit.confirmed(replace = true))
    }
}
