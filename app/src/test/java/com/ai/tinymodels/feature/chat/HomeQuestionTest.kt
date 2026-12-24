package com.ai.tinymodels.feature.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeQuestionTest {
    @Test
    fun `a question from Home is sent as soon as the model is ready`() {
        assertFalse(sendsHomeQuestion("Hi", "Hi", canSend = true, modelReady = false))
        assertFalse(sendsHomeQuestion("Hi", "Hi", canSend = false, modelReady = true))
        assertTrue(sendsHomeQuestion("Hi", "Hi", canSend = true, modelReady = true))
    }

    @Test
    fun `it is left alone once somebody changes it, and nothing is sent without one`() {
        assertFalse(sendsHomeQuestion("Hi", "Hi there", canSend = true, modelReady = true))
        assertFalse(sendsHomeQuestion("Hi", "", canSend = true, modelReady = true))
        assertFalse(sendsHomeQuestion(null, "", canSend = true, modelReady = true))
        assertFalse(sendsHomeQuestion("  ", "  ", canSend = true, modelReady = true))
    }
}
