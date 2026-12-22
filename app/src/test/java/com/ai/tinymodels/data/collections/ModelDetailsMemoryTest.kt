package com.ai.tinymodels.data.collections

import com.ai.tinymodels.domain.model.ModelDetails
import com.ai.tinymodels.domain.repository.CollectionPrefillBudget
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ModelDetailsMemoryTest {
    @Test fun foregroundRetriesWhenSharedPrefillRunsOutOfBudget() = runTest {
        val memory = ModelDetailsMemory()
        val budget = CollectionPrefillBudget(0)
        val unblock = CompletableDeferred<Unit>()
        val prefill = async(budget) {
            runCatching {
                memory.getOrLoad("o/m") {
                    unblock.await()
                    budget.claimRequest()
                    error("unexpected network call")
                }
            }
        }
        runCurrent()
        val details = ModelDetails("o/m", null, null, null, emptyList(), null, null, null, null,
            emptyList(), null, null, null, false, emptyList(), null)
        val foreground = async { runCatching { memory.getOrLoad("o/m") { details } } }
        runCurrent()
        unblock.complete(Unit)
        assertTrue(prefill.await().isFailure)
        assertEquals(details, foreground.await().getOrNull())
    }
}
