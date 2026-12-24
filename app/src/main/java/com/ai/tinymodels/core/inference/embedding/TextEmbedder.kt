package com.ai.tinymodels.core.inference.embedding

import com.ai.tinymodels.llama.EmbedderApi
import java.util.concurrent.Executors
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Turns texts into vectors that are close together when the texts mean similar things. */
internal interface TextEmbedder {
    suspend fun embed(texts: List<String>): List<FloatArray>
    suspend fun close()
}

/** Our own engine. One thread makes every call, so nothing is freed while it is still in use. */
internal class NativeTextEmbedder private constructor(
    private val api: EmbedderApi,
    private val thread: java.util.concurrent.ExecutorService,
    private var handle: Long
) : TextEmbedder {
    private val dispatcher = thread.asCoroutineDispatcher()

    override suspend fun embed(texts: List<String>): List<FloatArray> = texts.map { text ->
        // One at a time, so a cancelled caller waits for a single passage at most.
        currentCoroutineContext().ensureActive()
        withContext(NonCancellable + dispatcher) { api.embed(handle, arrayOf(text.toByteArray())).single() }
    }

    override suspend fun close() {
        withContext(NonCancellable + dispatcher) {
            if (handle != 0L) api.freeEmbedder(handle)
            handle = 0
        }
        thread.shutdown()
    }

    companion object {
        suspend fun open(api: EmbedderApi, path: String): NativeTextEmbedder {
            val thread = Executors.newSingleThreadExecutor { Thread(it, "text-embedder").apply { isDaemon = true } }
            return try {
                withContext(NonCancellable + thread.asCoroutineDispatcher()) {
                    check(api.cpuLibrary.isNotEmpty()) { "This phone's processor is not supported" }
                    NativeTextEmbedder(api, thread, api.loadEmbedder(path.toByteArray(), THREADS))
                }
            } catch (failure: Throwable) {
                thread.shutdown()
                throw failure
            }
        }

        /** Leaves the other fast cores to a reply that may be running. */
        private const val THREADS = 2
    }
}

/**
 * Owns the search model. It stays in memory only while a screen that asked for it is open, or for
 * the length of one job, and is freed as soon as the last one is done.
 */
class EmbedderHost internal constructor(
    private val installed: () -> Boolean,
    private val open: suspend () -> TextEmbedder
) {
    private val mutex = Mutex()
    private val holders = mutableSetOf<Any>()
    private var embedder: TextEmbedder? = null

    suspend fun retain(owner: Any) = mutex.withLock { holders += owner }

    suspend fun release(owner: Any) = withContext(NonCancellable) {
        mutex.withLock {
            holders -= owner
            closeIfUnused()
        }
    }

    /** The vector for a question, or null when the search model is not downloaded. */
    suspend fun question(text: String): FloatArray? = embed(listOf("query: $text"))?.single()

    /** Vectors for document text, or null when the search model is not downloaded. */
    suspend fun passages(texts: List<String>): List<FloatArray>? = embed(texts.map { "passage: $it" })

    private suspend fun embed(texts: List<String>): List<FloatArray>? = mutex.withLock {
        if (!installed()) return@withLock null
        try {
            (embedder ?: open().also { embedder = it }).embed(texts)
        } finally {
            withContext(NonCancellable) { closeIfUnused() }
        }
    }

    private suspend fun closeIfUnused() {
        if (holders.isNotEmpty()) return
        embedder?.close()
        embedder = null
    }
}
