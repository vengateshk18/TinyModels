package com.ai.tinymodels.feature.models.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelPublisherTest {
    @Test fun thePublisherIsTheOwnerBeforeTheSlash() {
        assertEquals("google", modelPublisher("google/gemma-3n-E2B-it-litert-lm"))
        assertEquals("unsloth", modelPublisher(" unsloth /Qwen3-GGUF"))
    }

    @Test fun aModelIdWithoutAnOwnerHasNoPublisher() {
        assertNull(modelPublisher("gemma-3n"))
        assertNull(modelPublisher("/gemma-3n"))
        assertNull(modelPublisher(""))
    }
}
