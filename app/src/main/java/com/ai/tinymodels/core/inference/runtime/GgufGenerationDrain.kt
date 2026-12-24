package com.ai.tinymodels.core.inference.runtime

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The bundled engine's callbackFlow launches a structured IO child that calls JNI.
 * Its collector Job completes only after that child returns. Done/Error callbacks and
 * sending a stop request are not evidence that native code has released its resources.
 *
 * Only the runtime mutex may start a new round. An abandoned producer is independently
 * owned by the runtime, so even an uncooperative JNI call cannot block the caller or
 * release the model it still uses.
 */
internal class GgufGenerationDrain(private val scope: CoroutineScope) {
    @Volatile
    var activeJob: Job? = null
        private set

    val isSafeToReuse: Boolean get() = activeJob?.isCompleted != false
    @Volatile private var abortConsumer: (() -> Unit)? = null

    /** End the caller's wait without pretending the producer has returned from JNI. */
    fun abortActiveRound() {
        abortConsumer?.invoke()
    }

    /** A replacement send waits briefly for an abandoned producer, not for its stop flag. */
    suspend fun awaitNativeReturn(timeoutMs: Long): Boolean {
        val previous = activeJob ?: return true
        if (previous.isCompleted) return true
        return withTimeoutOrNull(timeoutMs) {
            previous.join()
            true
        } ?: false
    }

    /** Invalidates any deferred cleanup associated with an earlier, completed model load. */
    fun forgetCompleted() {
        check(isSafeToReuse)
        activeJob = null
    }

    suspend fun <T> collect(
        events: Flow<T>,
        drainMs: Long,
        cancelGraceMs: Long,
        requestStop: () -> Unit,
        onDrained: (elapsedMs: Long, forced: Boolean) -> Unit,
        onEvent: (T) -> Boolean,
    ) {
        check(isSafeToReuse) { "The GGUF engine is still stopping its previous request" }
        val stream = Channel<T>(Channel.BUFFERED)
        val worker = scope.launch(start = CoroutineStart.LAZY) {
            // Record producer errors on the channel, not as an uncaught process-level exception.
            try {
                events.collect { stream.send(it) }
            } catch (failure: Throwable) {
                stream.close(failure)
            }
        }
        abortConsumer = {
            stream.close(IllegalStateException("The GGUF model was released; try again after it finishes stopping"))
            worker.cancel()
        }
        activeJob = worker
        worker.invokeOnCompletion { stream.close(it) }
        worker.start()
        try {
            for (event in stream) {
                if (!onEvent(event)) continue
                val startedAt = System.nanoTime()
                requestStop()
                val drained = withTimeoutOrNull(drainMs) {
                    for (ignored in stream) { /* discard the tail after the tool call */ }
                    worker.join()
                    true
                } ?: false
                if (!drained) {
                    worker.cancel() // Invokes the vendor's awaitClose, including its stop hook.
                    // Cancellation works for a stream that only completes on cancel, but
                    // we must still observe it actually end before resetting the KV cache.
                    withTimeoutOrNull(cancelGraceMs) { worker.join() }
                }
                onDrained((System.nanoTime() - startedAt) / 1_000_000, !drained)
                check(isSafeToReuse) { "The GGUF engine did not stop; retry after it finishes" }
                return
            }
            worker.join()
        } finally {
            abortConsumer = null
            if (!worker.isCompleted) {
                // The session coroutine (stop button, model swap, or error) can leave
                // promptly. The runtime will keep the native model quarantined.
                runCatching(requestStop)
                worker.cancel()
            }
            stream.cancel()
        }
    }
}
