package com.ai.tinymodels.feature.widget

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

internal fun widgetRefreshObserver(requestRefresh: () -> Unit): LifecycleEventObserver =
    LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_STOP) {
            requestRefresh()
        }
    }
