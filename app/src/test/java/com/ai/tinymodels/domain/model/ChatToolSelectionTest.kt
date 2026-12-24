package com.ai.tinymodels.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatToolSelectionTest {
    @Test fun roundTripsThroughTheDatabaseText() {
        val selection = ChatToolSelection(setOf("device_snapshot", "calculator"), setOf("builtin-short-answers", "notes"))
        val text = selection.encode()
        assertEquals("tools=calculator,device_snapshot;skills=builtin-short-answers,notes", text)
        assertEquals(selection, ChatToolSelection.decode(text))
    }

    @Test fun emptyAndUnknownTextMeanNothingSelected() {
        assertEquals("", ChatToolSelection.NONE.encode())
        assertEquals(ChatToolSelection.NONE, ChatToolSelection.decode(null))
        assertEquals(ChatToolSelection.NONE, ChatToolSelection.decode(""))
        assertEquals(ChatToolSelection.NONE, ChatToolSelection.decode("garbage"))
        assertEquals(ChatToolSelection(tools = setOf("calculator")), ChatToolSelection.decode("tools=calculator;skills="))
    }

    @Test fun togglingAddsAndRemoves() {
        val on = ChatToolSelection.NONE.withTool("calculator", true).withSkill("notes", true)
        assertEquals(ChatToolSelection(setOf("calculator"), setOf("notes")), on)
        assertEquals(ChatToolSelection.NONE, on.withTool("calculator", false).withSkill("notes", false))
    }
}
