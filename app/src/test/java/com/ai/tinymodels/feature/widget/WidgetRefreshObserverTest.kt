package com.ai.tinymodels.feature.widget

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetRefreshObserverTest {
    @Test
    fun `leaving the activity refreshes the widget for the launcher`() {
        val owner = TestLifecycleOwner()
        var refreshRequests = 0
        owner.lifecycle.addObserver(widgetRefreshObserver { refreshRequests++ })
        owner.lifecycle.currentState = Lifecycle.State.RESUMED
        refreshRequests = 0

        owner.lifecycle.currentState = Lifecycle.State.CREATED

        assertEquals(1, refreshRequests)
    }

    private class TestLifecycleOwner : LifecycleOwner {
        override val lifecycle = LifecycleRegistry.createUnsafe(this)
    }
}
