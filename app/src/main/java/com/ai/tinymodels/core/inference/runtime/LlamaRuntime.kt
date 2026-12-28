package com.ai.tinymodels.core.inference.runtime

import android.util.Log
import com.ai.tinymodels.core.common.InferenceError
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.common.TinyLog
import com.ai.tinymodels.core.inference.InferenceException
import com.ai.tinymodels.core.inference.gguf.GgufContextBudget
import com.ai.tinymodels.core.inference.gguf.GgufDiagnostics
import com.ai.tinymodels.core.inference.gguf.GgufMetadataReader
import com.ai.tinymodels.domain.model.InferenceSettings
import com.ai.tinymodels.domain.model.ModelFormat
import com.ai.tinymodels.llama.LlamaApi
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * GGUF models on our own build of llama.cpp (the :llama-engine module).
 */
internal class LlamaRuntime(
    private val api: LlamaApi,
    private val memory: () -> MemoryUtils.MemorySnapshot
) : ModelRuntime {
    @Volatile private var engine: LlamaEngine? = null

    override val format = ModelFormat.GGUF
    override val supportsToolCalling = true
    override fun detectVisionSupport(modelFile: File) = findVisionProjector(modelFile) != null
    override val isInitialized: Boolean get() = engine != null
    override fun extractedMaxTokens(): Int? = engine?.contextTokens

    override suspend fun initialize(request: RuntimeInitRequest) = withContext(Dispatchers.IO) {
        close()
        val guard = NativeLoadGuard(File(request.cacheDir, GUARD_DIR).apply { mkdirs() }, InferenceSettings.DEFAULT_CONTEXT_TOKENS)
        val plan = guard.plan(request)
        guard.markStarted(request)
        try { load(plan) } finally { guard.markReturned() }
    }

    private suspend fun load(request: RuntimeInitRequest) {
        val file = request.modelFile
        val metadata = runCatching { GgufMetadataReader.read(file) }
            .onFailure { TinyLog.w(TAG, "Metadata unreadable: ${it.message}") }.getOrNull()
        val original = if (request.enableVision) findVisionProjector(file) else null
        val projector = original?.let { fastPhotoReader(it, File(request.cacheDir, PHOTO_READER_DIR)) ?: it }
        val free = memory()
        val context = GgufContextBudget.chooseContextTokens(
            modelMaxContext = metadata?.contextLength ?: request.maxNumTokens,
            requestedTokens = if (request.contextMemory != null) 0 else request.maxNumTokens,
            modelBytes = file.length(),
            projectorBytes = projector?.length() ?: 0,
            availableBytes = free.availableBytes,
            totalRamBytes = free.totalBytes,
            kvBytesPerToken = GgufContextBudget.estimateKvBytesPerToken(metadata)
        )
        ggufLog("load: arch=${metadata?.architecture} ctx=$context ${GgufDiagnostics.describe(file)}")
        engine = try {
            try {
                open(file, projector, context)
            } catch (failure: IllegalStateException) {
                if (failure is CancellationException || projector == original) throw failure
                TinyLog.w(TAG, "The fast photo reader did not load (${failure.message}); using the original")
                projector?.delete()
                open(file, original, context)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            // A missing native library is a LinkageError, not an Exception.
            if (failure !is Exception && failure !is LinkageError) throw failure
            val isProjector = GgufDiagnostics.looksLikeProjectorName(file.name) ||
                GgufDiagnostics.isProjectorArchitecture(metadata?.architecture)
            val reason = GgufDiagnostics.failureReason(GgufDiagnostics.readHeader(file), metadata, isProjector)
            throw InferenceException(InferenceError.LoadFailed("GGUF load failed: ${failure.message}. $reason", failure))
        }
    }

    private suspend fun open(model: File, projector: File?, context: Int) = NativeLlamaEngine.open(
        api, model.absolutePath, projector?.absolutePath, context, threadsFor(Runtime.getRuntime().availableProcessors())
    )

    /**
     * The quicker copy of [original], made the first time and kept in the cache. Only one is kept,
     * because it takes about half a gigabyte. Null when there is nothing to gain or no room.
     */
    private fun fastPhotoReader(original: File, dir: File): File? {
        val fast = File(dir, "${original.length()}-${original.lastModified()}-${original.name}")
        if (fast.isFile) return fast
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        if (dir.usableSpace < original.length()) return null
        val started = System.nanoTime()
        val unfinished = File(dir, "unfinished")
        val made = try {
            api.cpuLibrary // loads the native library
            api.writeCompactProjector(original.absolutePath.toByteArray(), unfinished.absolutePath.toByteArray())
        } catch (failure: IllegalStateException) {
            TinyLog.w(TAG, "Photo reader not converted: ${failure.message}")
            false
        }
        ggufLog("load: fast photo reader made=$made in ${(System.nanoTime() - started) / 1_000_000}ms")
        return fast.takeIf { made && unfinished.renameTo(it) }
    }

    override fun createSession(request: SessionRequest): ChatSession =
        LlamaChatSession(engine ?: throw InferenceException(InferenceError.NoModelLoaded), request)

    override suspend fun close() {
        engine?.close()
        engine = null
    }

    companion object {
        private const val TAG = "LlamaRuntime"
        const val GUARD_DIR = "llama-engine"
        const val PHOTO_READER_DIR = "photo-reader"

        /** Phones pair fast and slow cores. Using all of them makes the fast ones wait. */
        fun threadsFor(cores: Int): Int = (cores - 2).coerceIn(2, 4)
    }
}

internal fun ggufLog(message: String) {
    Log.i("GGUF_LOAD", message)
}
