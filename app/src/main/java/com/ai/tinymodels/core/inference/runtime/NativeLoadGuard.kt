package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.domain.model.BackendPreference
import java.io.File

/**
 * Remembers native model loads that killed the process (a C++ abort cannot be caught in Kotlin)
 * so the next load of that file uses the safest settings instead of crashing again.
 *
 * A marker naming the model is written before the native call and removed when it returns or
 * throws. A marker still present on the next load means the process died inside the call; that
 * model (by path and size) is then remembered as needing CPU and the default context.
 * Every file error is ignored: the guard must never be the reason a model fails to load.
 */
internal class NativeLoadGuard(private val dir: File, private val defaultTokens: Int) {
    private val pending get() = File(dir, PENDING)
    private val unsafe get() = File(dir, UNSAFE)

    /** True when an earlier load of this file never came back. */
    fun crashedBefore(request: RuntimeInitRequest): Boolean {
        settlePending()
        return key(request) in runCatching { unsafe.readLines() }.getOrDefault(emptyList())
    }

    fun plan(request: RuntimeInitRequest): RuntimeInitRequest {
        if (!crashedBefore(request)) return request
        return request.copy(
            backend = BackendPreference.CPU,
            maxNumTokens = minOf(request.maxNumTokens, defaultTokens),
            contextMemory = null
        )
    }

    fun markStarted(request: RuntimeInitRequest) {
        runCatching { pending.writeText(key(request)) }
    }

    fun <T> attempt(request: RuntimeInitRequest, load: () -> T): T {
        markStarted(request)
        try {
            return load()
        } finally {
            markReturned()
        }
    }

    fun markReturned() {
        runCatching { pending.delete() }
    }

    /** Moves a marker left by a dead process into the remembered list. */
    private fun settlePending() {
        val crashedKey = runCatching { pending.takeIf(File::isFile)?.readText() }.getOrNull() ?: return
        runCatching {
            val known = if (unsafe.isFile) unsafe.readLines() else emptyList()
            if (crashedKey !in known) unsafe.appendText(crashedKey + "\n")
            pending.delete()
        }
    }

    private fun key(request: RuntimeInitRequest): String =
        "${request.modelFile.absolutePath}|${request.modelFile.length()}"

    private companion object {
        const val PENDING = "native-load.pending"
        const val UNSAFE = "native-load.unsafe"
    }
}
