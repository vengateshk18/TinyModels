package com.ai.tinymodels.data.collections

import com.ai.tinymodels.core.network.HttpException
import com.ai.tinymodels.domain.repository.CollectionPrefillBudget
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CollectionRateLimitTest {
    @Test fun honorsRetryAfterAndSharesTheWait() = runTest {
        val limiter = CollectionRateLimit(monotonicMs = { testScheduler.currentTime })
        var firstCalls = 0
        var secondCalls = 0
        val first = async {
            limiter.request {
                if (++firstCalls == 1) throw HttpException(429, "busy", "3")
                "first"
            }
        }
        runCurrent()
        assertEquals(3, limiter.pauseSeconds.value)
        val second = async { limiter.request { secondCalls++; "second" } }
        runCurrent()
        assertEquals(0, secondCalls)
        advanceTimeBy(2_999)
        runCurrent()
        assertFalse(first.isCompleted)
        assertFalse(second.isCompleted)
        advanceTimeBy(1)
        runCurrent()
        assertEquals("first", first.await())
        assertEquals("second", second.await())
        assertNull(limiter.pauseSeconds.value)
        assertEquals(2, firstCalls)
        assertEquals(1, secondCalls)
    }

    @Test fun theLongestRetryAfterAlsoProtectsOverlappingRequests() = runTest {
        val limiter = CollectionRateLimit(monotonicMs = { testScheduler.currentTime })
        val networkResponses = List(2) { CompletableDeferred<Unit>() }
        var retried = 0
        val requests = listOf("3", "7").mapIndexed { index, wait ->
            async {
                var first = true
                limiter.request {
                    if (first) {
                        first = false
                        networkResponses[index].await()
                        throw HttpException(429, "busy", wait)
                    }
                    retried++
                }
            }
        }
        runCurrent()
        networkResponses[0].complete(Unit)
        runCurrent()
        networkResponses[1].complete(Unit)
        runCurrent()
        advanceTimeBy(3_000)
        runCurrent()
        assertEquals(0, retried)
        advanceTimeBy(4_000)
        runCurrent()
        requests.forEach { it.await() }
        assertEquals(2, retried)
    }

    @Test fun limitsColdScanRequestsAcrossBothKindsOfWork() = runTest {
        val limiter = CollectionRateLimit(monotonicMs = { testScheduler.currentTime })
        val budget = CollectionPrefillBudget(2)
        var requests = 0
        withContext(budget) {
            repeat(2) { limiter.request { requests++ } }
            assertTrue(runCatching { limiter.request { requests++ } }.isFailure)
        }
        assertTrue(budget.exhausted)
        assertEquals(2, requests)
        limiter.request { requests++ } // Explicit user actions may continue after prefill.
        assertEquals(3, requests)
    }
}
