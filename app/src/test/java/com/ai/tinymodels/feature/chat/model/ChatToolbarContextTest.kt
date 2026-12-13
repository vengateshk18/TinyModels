package com.ai.tinymodels.feature.chat.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatToolbarContextTest {
    @Test fun hidesEstimatesWhenThereIsNoBudgetOrAReadingIsInvalid() {
        assertNull(chatToolbarContext(200, 0))
        assertNull(chatToolbarContext(-1, 4_096))
    }

    @Test fun roundsPercentageWithoutAdvancingWarningBeforeTheRealThreshold() {
        assertEquals(ChatToolbarContext(34, 0.342f, ChatToolbarTone.NORMAL), chatToolbarContext(342, 1000))
        assertEquals(ChatToolbarTone.NORMAL, chatToolbarContext(799, 1000)?.tone)
        assertEquals(ChatToolbarTone.NEAR_LIMIT, chatToolbarContext(800, 1000)?.tone)
        assertEquals(ChatToolbarTone.NEAR_LIMIT, chatToolbarContext(899, 1000)?.tone)
        assertEquals(ChatToolbarTone.AT_LIMIT, chatToolbarContext(900, 1000)?.tone)
    }

    @Test fun safelyClampsAReportedOverflowAtFull() {
        assertEquals(ChatToolbarContext(100, 1f, ChatToolbarTone.AT_LIMIT), chatToolbarContext(10_000, 4_096))
    }
}
