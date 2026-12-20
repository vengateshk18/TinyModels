package com.ai.tinymodels.feature.server

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** UI preflight only. The ModelManager's native reservation is the atomic arbiter. */
internal fun isAppServerSharing(): Boolean =
    AppServerController.state.value.ownsRuntime || ServerDispatch.state.value != null

@Composable
internal fun appServerSharing(): Boolean {
    val lifecycle by AppServerController.state.collectAsStateWithLifecycle()
    val route by ServerDispatch.state.collectAsStateWithLifecycle()
    return lifecycle.ownsRuntime || route != null
}
