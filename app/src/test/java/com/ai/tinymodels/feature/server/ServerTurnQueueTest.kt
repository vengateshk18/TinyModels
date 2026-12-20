package com.ai.tinymodels.feature.server

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class ServerTurnQueueTest {
    @Test fun cancelWaitingCallerReclaimsSlotWithoutStartingItsGeneration() = runTest {
        val turns = ServerTurnQueue(capacity = 1)
        val release = CompletableDeferred<Unit>()
        val entries = mutableListOf<String>()
        val first = launch { turns.run(ServerTurnSource.API) { release.await() } }
        val queued = launch { turns.run(ServerTurnSource.GAME) { entries += "cancelled" } }
        testScheduler.runCurrent()
        assertEquals(1, turns.occupancy.waiting)
        assertTrue(runCatching { turns.run(ServerTurnSource.CHAT) {} }.exceptionOrNull() is ServerQueueFull)
        assertTrue(runCatching { turns.run(ServerTurnSource.SWITCH, idleOnly = true) {} }.exceptionOrNull() is ServerNotIdle)
        queued.cancelAndJoin()
        val next = launch { turns.run(ServerTurnSource.CHAT) { entries += "chat" } }
        testScheduler.runCurrent()
        release.complete(Unit)
        first.join(); next.join()
        assertEquals(listOf("chat"), entries)
        assertEquals(0, turns.occupancy.waiting)
        assertNull(turns.occupancy.active)
    }

    @Test fun stoppingCancelsWaitersAndAwaitsDrainingNativeWork() = runTest {
        val turns = ServerTurnQueue()
        val release = CompletableDeferred<Unit>()
        val first = launch { turns.run(ServerTurnSource.CHAT) {
            try { awaitCancellation() } finally { withContext(NonCancellable) { release.await() } }
        } }
        val queued = launch { turns.run(ServerTurnSource.API) { fail("must not execute") } }
        testScheduler.runCurrent()
        turns.close()
        val drain = launch { turns.awaitDrained() }
        testScheduler.runCurrent()
        assertTrue(queued.isCancelled)
        assertFalse(drain.isCompleted)
        assertEquals(ServerTurnSource.CHAT, turns.occupancy.active)
        release.complete(Unit)
        first.join(); drain.join()
        assertNull(turns.occupancy.active)
    }
}
