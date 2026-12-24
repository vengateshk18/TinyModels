package com.ai.tinymodels.data.collections

import com.ai.tinymodels.domain.model.ModelDetails
import com.ai.tinymodels.domain.repository.CollectionPrefillBudget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Cache full detail payloads so collection verification and both detail screens share a lookup. */
internal class ModelDetailsMemory(private val now: () -> Long = System::currentTimeMillis) {
    private data class Entry(val value: ModelDetails, val at: Long)

    private val monitor = Any()
    private val cache = LinkedHashMap<String, Entry>(16, 0.75f, true)
    private val inFlight = mutableMapOf<String, CompletableDeferred<ModelDetails>>()

    suspend fun getOrLoad(id: String, fetch: suspend () -> ModelDetails): ModelDetails {
        while (true) {
            val owner = CompletableDeferred<ModelDetails>()
            val existing = synchronized(monitor) {
                cache[id]?.let {
                    if (now() - it.at in 0 until TTL_MS) return it.value
                    cache.remove(id)
                }
                inFlight[id].also { if (it == null) inFlight[id] = owner }
            }
            if (existing != null) {
                try {
                    return existing.await()
                } catch (_: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    continue
                } catch (limit: CollectionPrefillBudget.LimitReached) {
                    // A foreground caller must not inherit a background scan's cap.
                    if (currentCoroutineContext()[CollectionPrefillBudget] != null) throw limit
                    continue
                }
            }
            try {
                val value = fetch()
                synchronized(monitor) {
                    cache[id] = Entry(value, now())
                    while (cache.size > CAPACITY) cache.remove(cache.entries.first().key)
                }
                owner.complete(value)
                return value
            } catch (failure: Throwable) {
                synchronized(monitor) { if (inFlight[id] === owner) inFlight.remove(id) }
                owner.completeExceptionally(failure)
                throw failure
            } finally {
                synchronized(monitor) { if (inFlight[id] === owner) inFlight.remove(id) }
            }
        }
    }

    private companion object {
        const val TTL_MS = 10 * 60_000L
        const val CAPACITY = 200
    }
}
