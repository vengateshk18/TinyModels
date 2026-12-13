package com.ai.tinymodels.feature.server

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ServerCleanupTest {
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun cancellationClosesTransportAndThenPublishesStopped() = runTest {
        val events = mutableListOf<String>()
        val service = launch {
            try {
                awaitCancellation()
            } finally {
                finishServerSession(
                    closeTransport = { events += "transport closed" },
                    releaseEngine = {
                        kotlinx.coroutines.delay(5)
                        events += "engine released"
                    },
                    publishStopped = { events += "stopped" },
                )
            }
        }
        runCurrent()
        service.cancelAndJoin()
        assertEquals(listOf("transport closed", "engine released", "stopped"), events)
    }
}
