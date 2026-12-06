package com.ai.tinymodels.feature.chat.model

import org.junit.Assert.assertEquals
import org.junit.Test

class NewChatModelActionTest {

    @Test
    fun `a model explicitly chosen on Home takes precedence over the loaded model and auto load setting`() {
        assertEquals(
            NewChatModelAction.LOAD_PREFERRED,
            newChatModelAction(preferredModelId = "selected", loadedModelId = "previous", autoLoad = false)
        )
    }

    @Test
    fun `opening chat without a selection respects manual loading`() {
        assertEquals(NewChatModelAction.KEEP_CURRENT, newChatModelAction(null, null, autoLoad = false))
        assertEquals(NewChatModelAction.AUTO_LOAD, newChatModelAction(null, null, autoLoad = true))
        assertEquals(NewChatModelAction.KEEP_CURRENT, newChatModelAction("selected", "selected", autoLoad = true))
    }
}
