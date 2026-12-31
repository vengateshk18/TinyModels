package com.ai.tinymodels.feature.chat.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatComposerTest {
    @Test fun `only empty drafts offer voice mode`() {
        assertEquals(ComposerAction.VOICE, action())
        assertEquals(ComposerAction.VOICE, action("   "))
        assertEquals(ComposerAction.SEND, action("message"))
        assertEquals(ComposerAction.SEND, action(photo = true))
        assertEquals(ComposerAction.SEND, action("mixed", photo = true))
        assertEquals(ComposerAction.SEND, action(voiceAvailable = false))
    }

    @Test fun `a file alone can be sent and is not a reason for voice mode`() {
        assertEquals(ComposerAction.SEND, ComposerPolicy.action("", false, true, false, false, false, false, hasDocuments = true))
        assertTrue(ComposerPolicy.canSubmit("", hasPhoto = false, supportsVision = false, ready = true, hasDocuments = true))
        assertFalse(ComposerPolicy.canSubmit("", hasPhoto = false, supportsVision = false, ready = false, hasDocuments = true))
    }

    @Test fun `active work takes precedence over both send and voice mode`() {
        for (draft in listOf("", "draft")) {
            assertEquals(ComposerAction.FINISH_DICTATION, action(draft, recording = true))
            assertEquals(ComposerAction.PROCESSING, action(draft, processing = true))
            assertEquals(ComposerAction.STOP, action(draft, generating = true))
            assertEquals(ComposerAction.COMPACTING, action(draft, compacting = true))
        }
    }

    @Test fun `a disabled or incompatible draft cannot be submitted from the keyboard`() {
        fun canSubmit(text: String, photo: Boolean, vision: Boolean, ready: Boolean) =
            ComposerPolicy.canSubmit(text, photo, vision, ready)
        assertFalse(canSubmit("  ", false, true, true))
        assertFalse(canSubmit("text", true, false, true))
        assertFalse(canSubmit("text", false, false, false))
        assertTrue(canSubmit("text", false, false, true))
        assertTrue(canSubmit("", true, true, true))
    }

    @Test fun `short wide layouts move the editor inline while portrait and tablets keep two tiers`() {
        assertFalse(ComposerPolicy.inline(360, 740))
        assertFalse(ComposerPolicy.inline(320, 280))
        assertTrue(ComposerPolicy.inline(568, 320))
        assertTrue(ComposerPolicy.inline(780, 390))
        assertFalse(ComposerPolicy.inline(840, 1024))
    }

    @Test fun `fallback tracks only the last real RMS samples and never fabricates missing levels`() {
        assertEquals(emptyList<Float>(), ComposerPolicy.appendRms(emptyList(), Float.NaN))
        var history = ComposerPolicy.appendRms(emptyList(), -4f)
        assertEquals(listOf(0f), history)
        history = ComposerPolicy.appendRms(history, 4f)
        assertEquals(listOf(0f, .5f), history)
        repeat(32) { history = ComposerPolicy.appendRms(history, 18f) }
        assertEquals(List(24) { 1f }, history)
    }

    private fun action(
        text: String = "",
        photo: Boolean = false,
        voiceAvailable: Boolean = true,
        recording: Boolean = false,
        processing: Boolean = false,
        generating: Boolean = false,
        compacting: Boolean = false
    ) = ComposerPolicy.action(text, photo, voiceAvailable, recording, processing, generating, compacting)
}
