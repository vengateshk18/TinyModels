package com.ai.tinymodels.core.inference.scoring

import com.ai.tinymodels.llama.ScorerApi
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** A model that answers with single tokens. */
interface TokenScorer {
    /** For each row, how strongly the model believes in each of the [wanted] next tokens. */
    suspend fun read(rows: List<IntArray>, wanted: IntArray): List<FloatArray>
    suspend fun close()
}

/** Our own engine. One thread makes every call, so nothing is freed while it is still in use. */
internal class NativeTokenScorer private constructor(
    private val api: ScorerApi, private val thread: ExecutorService, private var handle: Long
) : TokenScorer {
    private val dispatcher = thread.asCoroutineDispatcher()

    override suspend fun read(rows: List<IntArray>, wanted: IntArray): List<FloatArray> =
        // The engine reads this many at once; between two groups a player who leaves is noticed.
        rows.chunked(ROWS).flatMap { group ->
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable + dispatcher) {
                check(handle != 0L) { "The model is closed" }
                val flat = IntArray(group.sumOf { it.size })
                var at = 0
                for (row in group) { row.copyInto(flat, at); at += row.size }
                val scores = api.score(handle, flat, IntArray(group.size) { group[it].size }, wanted)
                List(group.size) { scores.copyOfRange(it * wanted.size, (it + 1) * wanted.size) }
            }
        }

    override suspend fun close() {
        withContext(NonCancellable + dispatcher) {
            if (handle != 0L) api.freeScorer(handle)
            handle = 0
        }
        thread.shutdown()
    }

    companion object {
        private const val ROWS = 16

        suspend fun open(api: ScorerApi, path: String, threads: Int): NativeTokenScorer {
            val thread = Executors.newSingleThreadExecutor { Thread(it, "token-scorer").apply { isDaemon = true } }
            return try {
                withContext(NonCancellable + thread.asCoroutineDispatcher()) {
                    check(api.cpuLibrary.isNotEmpty()) { "This phone's processor is not supported" }
                    NativeTokenScorer(api, thread, api.loadScorer(path.toByteArray(), threads))
                }
            } catch (failure: Throwable) {
                thread.shutdown()
                throw failure
            }
        }
    }
}
