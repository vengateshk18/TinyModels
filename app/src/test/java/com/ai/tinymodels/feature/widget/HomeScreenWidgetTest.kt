package com.ai.tinymodels.feature.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeScreenWidgetTest {
    @Test
    fun `Settings offers a pin target for each registered home widget`() {
        assertEquals(
            listOf(TinyModelsWidgetReceiver::class.java, TodayPaperWidgetReceiver::class.java, DailyChallengeWidgetReceiver::class.java),
            HomeScreenWidget.entries.map { it.receiver }
        )
    }
}
