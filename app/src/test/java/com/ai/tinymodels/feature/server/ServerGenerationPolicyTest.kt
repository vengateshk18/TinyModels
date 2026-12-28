package com.ai.tinymodels.feature.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerGenerationPolicyTest {
    @Test fun rejectsAnInputThatWouldSilentlyLoseContext() {
        assertTrue(!serverPromptFits(listOf("x".repeat(4000), "question"), 512, 128))
        assertTrue(serverPromptFits(listOf("answer briefly", "question"), 512, 128))
    }

    @Test fun capsOutputAgainstTheModelContext() {
        assertEquals(16, serverOutputLimit(16, 512))
        assertEquals(128, serverOutputLimit(400, 512))
    }

    @Test fun onlyUnseenAnswerCharactersAreEmitted() {
        assertEquals(" world", serverDelta("hello", "hello world"))
        assertEquals("", serverDelta("hello", "hello"))
    }
}
