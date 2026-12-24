package com.ai.tinymodels.feature.server

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Keep the terminal UI update inside the same cleanup context as engine release. */
internal suspend fun finishServerSession(
    closeTransport: () -> Unit,
    releaseEngine: suspend () -> Unit,
    publishStopped: () -> Unit,
) = withContext(NonCancellable) {
    try {
        closeTransport()
        releaseEngine()
    } finally {
        publishStopped()
    }
}
