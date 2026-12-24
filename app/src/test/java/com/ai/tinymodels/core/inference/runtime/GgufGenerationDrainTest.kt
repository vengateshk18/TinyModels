package com.ai.tinymodels.core.inference.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GgufGenerationDrainTest {
    @Test fun drainDeadlineCancelsSilentStreamAndPermitsNextRoundAfterCompletion() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val drain = GgufGenerationDrain(scope)
        val received = mutableListOf<String>()
        val force = mutableListOf<Boolean>()
        try {
            withTimeout(5_000) {
                drain.collect(
                    flow {
                        emit("tool")
                        awaitCancellation()
                    },
                    drainMs = 30,
                    cancelGraceMs = 1_000,
                    requestStop = {},
                    onDrained = { _, forced -> force += forced },
                ) {
                    received += it
                    true
                }
                assertEquals(listOf(true), force)
                assertTrue(drain.isSafeToReuse)
                drain.collect(flowOf("next"), 30, 1_000, {}, { _, _ -> }) {
                    received += it
                    false
                }
                assertEquals(listOf("tool", "next"), received)
            }
        } finally {
            scope.cancel()
        }
    }

    @Test fun unacknowledgedNativeReturnQuarantinesEngineUntilLateCompletion() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val drain = GgufGenerationDrain(scope)
        val releaseNative = CompletableDeferred<Unit>()
        try {
            withTimeout(5_000) {
                val pending = flow {
                    try {
                        emit("tool")
                    } finally {
                        // A JNI call can be non-cooperative: only its return can end ownership.
                        withContext(NonCancellable) { releaseNative.await() }
                    }
                }
                val failure = runCatching {
                    drain.collect(pending, 30, 30, {}, { _, _ -> }) { true }
                }.exceptionOrNull()
                assertTrue(failure is IllegalStateException)
                assertFalse(drain.isSafeToReuse)
                var tookEngine = false
                assertTrue(runCatching {
                    drain.collect(flowOf("new"), 30, 30, {}, { _, _ -> }) {
                        tookEngine = true
                        false
                    }
                }.exceptionOrNull() is IllegalStateException)
                assertFalse(tookEngine)
                releaseNative.complete(Unit)
                drain.activeJob?.join()
                assertTrue(drain.isSafeToReuse)
            }
        } finally {
            releaseNative.complete(Unit)
            scope.cancel()
        }
    }

    @Test fun explicitCloseEndsTheCollectorWhileNativeTeardownRemainsReserved() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val drain = GgufGenerationDrain(scope)
        val releaseNative = CompletableDeferred<Unit>()
        val handle = CompletableDeferred<Unit>()
        try {
            withTimeout(5_000) {
                val reply = launch {
                    val stillMapped = flow {
                        try {
                            emit("first")
                        } finally {
                            withContext(NonCancellable) { releaseNative.await() }
                        }
                    }
                    val ended = runCatching {
                        drain.collect(stillMapped, 1_000, 200, {}, { _, _ -> }) {
                            handle.complete(Unit)
                            false
                        }
                    }.exceptionOrNull()
                    assertTrue(ended is IllegalStateException)
                }
                handle.await()
                drain.abortActiveRound()
                reply.join()
                assertFalse(drain.isSafeToReuse)
                assertFalse(drain.awaitNativeReturn(20))
                launch { releaseNative.complete(Unit) }
                assertTrue(drain.awaitNativeReturn(1_000))
                assertTrue(drain.isSafeToReuse)
            }
        } finally {
            releaseNative.complete(Unit)
            scope.cancel()
        }
    }

    @Test fun completedDrainNeverForwardsTailAndDoesNotForceCancellation() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val drain = GgufGenerationDrain(scope)
        val stop = CompletableDeferred<Unit>()
        val seen = mutableListOf<String>()
        val force = mutableListOf<Boolean>()
        try {
            withTimeout(5_000) {
                drain.collect(
                    flow {
                        emit("tool")
                        stop.await()
                        emit("tail")
                    },
                    drainMs = 1_000,
                    cancelGraceMs = 1_000,
                    requestStop = { stop.complete(Unit) },
                    onDrained = { _, forced -> force += forced },
                ) {
                    seen += it
                    true
                }
                assertEquals(listOf("tool"), seen)
                assertEquals(listOf(false), force)
                assertTrue(drain.isSafeToReuse)
            }
        } finally {
            scope.cancel()
        }
    }
}
