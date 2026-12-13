package com.ai.tinymodels.feature.server.relay

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class RelayLifecycleTest {
    @Test fun closedSessionCannotBeReopened() = runBlocking {
        val relay = PersonalRelay()
        relay.close()
        relay.close()
        withTimeout(1000) { relay.awaitClosed() }
        val setup = "https://relay.example/#" + "a".repeat(32)
        assertTrue(runCatching { relay.connect(setup, 8080) }.exceptionOrNull() is IllegalStateException)
    }
}
