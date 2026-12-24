package com.ai.tinymodels.domain.usecase.model

import java.io.File
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * WorkManager reports queued jobs but not SAF imports, and cancellation can be
 * reported before a worker closes its files. Keep writers registered until the
 * Room update finishes. Transfers remain parallel; only cleanup holds the gate.
 */
internal object ModelStorageGate {
    private val admission = Mutex()
    private val writers = mutableListOf<File?>()
    // Serialize only final-file publication, not file reads or transfer I/O.
    private val publication = Mutex()

    suspend fun <T> publish(write: suspend () -> T): T = publication.withLock { write() }

    /** Null protects all model directories while an import resolves the file name. */
    suspend fun <T> transfer(directory: File?, write: suspend () -> T): T {
        admission.withLock { writers.add(directory) }
        return try {
            write()
        } finally {
            withContext(NonCancellable) { admission.withLock { writers.remove(directory) } }
        }
    }

    suspend fun clean(directory: File?, remove: suspend () -> Unit): Boolean = admission.withLock {
        if (writers.any { it == null || directory == null || directory == it }) return@withLock false
        remove()
        true
    }
}
