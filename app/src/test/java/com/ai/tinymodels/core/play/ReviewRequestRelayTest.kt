package com.ai.tinymodels.core.play

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The review request fires the instant a reply finishes, which may be while
 * no screen is collecting (voice mode, rotation). It must wait, not vanish.
 */
class ReviewRequestRelayTest {

    @Test
    fun `a request made before anyone collects is still delivered`() = runTest {
        val relay = ReviewRequestRelay()

        relay.request()

        assertEquals(Unit, relay.requests.first())
    }

    @Test
    fun `repeated requests before collecting collapse into one`() = runTest {
        val relay = ReviewRequestRelay()
        relay.request()
        relay.request()
        relay.request()

        val received = mutableListOf<Unit>()
        val job = launch { relay.requests.toList(received) }
        advanceUntilIdle()
        job.cancel()

        assertEquals(1, received.size)
    }

    @Test
    fun `a request made while collecting is delivered`() = runTest {
        val relay = ReviewRequestRelay()
        val received = mutableListOf<Unit>()
        val job = launch { relay.requests.toList(received) }
        advanceUntilIdle()

        relay.request()
        advanceUntilIdle()
        job.cancel()

        assertEquals(1, received.size)
    }
}
