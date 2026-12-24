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

    @Test fun aSamplerIsRefusedOnlyWhenTheEngineWouldIgnoreIt() {
        assertTrue(serverSamplerAllowed(acceptsSampler = true, temperature = .2f, topP = .9f))
        assertTrue(!serverSamplerAllowed(acceptsSampler = false, temperature = .2f, topP = null))
        assertTrue(!serverSamplerAllowed(acceptsSampler = false, temperature = null, topP = .9f))
        assertTrue(serverSamplerAllowed(acceptsSampler = false, temperature = null, topP = null))
    }
}
