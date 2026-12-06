package com.ai.tinymodels.feature.chat.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pins edge-to-edge phones and a readable, centered column on large tablets. */
class ChatLayoutPolicyTest {

    @Test
    fun `phone fills the width`() {
        assertNull(ChatLayoutPolicy.contentWidthDp(400))
    }

    @Test
    fun `small tablet fills the width`() {
        assertNull(ChatLayoutPolicy.contentWidthDp(600))
    }

    @Test
    fun `large tablet caps at the readable width`() {
        assertEquals(840, ChatLayoutPolicy.contentWidthDp(1200))
    }

    @Test
    fun `exactly at the cap fills the width`() {
        assertNull(ChatLayoutPolicy.contentWidthDp(840))
    }
}
