package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.common.TinyLog
import com.ai.tinymodels.core.common.DispatcherProvider
import com.ai.tinymodels.core.common.InferenceError
import com.ai.tinymodels.core.common.MemoryUtils
import com.ai.tinymodels.core.inference.InferenceException
import com.ai.tinymodels.core.inference.ModelVisionSupport
import com.ai.tinymodels.core.inference.tools.OpenApiChatTool
import com.ai.tinymodels.core.inference.tools.toJson
import com.ai.tinymodels.domain.model.BackendPreference
import com.ai.tinymodels.domain.model.InferenceSettings
import com.ai.tinymodels.domain.model.ModelFormat
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.tool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The LiteRT-LM (.litertlm) [ModelRuntime]: owns the process-wide [Engine]
 * and builds [ConversationSession]s on it.
 *
 * Vision handling: a vision backend + image slots are REQUIRED for photo
 * messages — but ONLY for multimodal models. Setting them on a text-only
 * model (no TF_LITE_VISION_ENCODER section) makes `createConversation()`
 * fail with NOT_FOUND, so [ModelManager] gates [RuntimeInitRequest.enableVision]
 * on [detectVisionSupport].
 */
@Singleton
class LitertLmRuntime @Inject constructor(
    private val dispatchers: DispatcherProvider
) : ModelRuntime {

    private var engine: Engine? = null
    private var activeRequest: RuntimeInitRequest? = null
    private var cachedContext: Pair<ModelFileStamp, ContextLimit>? = null

    override val format: ModelFormat = ModelFormat.LITERTLM

    override val supportsToolCalling: Boolean = true

    override val isInitialized: Boolean get() = engine != null

    override fun extractedMaxTokens(): Int? = activeRequest?.maxNumTokens

    override fun detectVisionSupport(modelFile: File): Boolean =
        ModelVisionSupport.supportsVision(modelFile)

    override suspend fun initialize(request: RuntimeInitRequest) {
        // Native engine construction blocks — always off the main thread.
        withContext(dispatchers.io) {
            // A load that aborted the process last time comes back as CPU with the default context.
            val planned = guardFor(request).plan(request)
            if (planned != request) TinyLog.w(TAG, "${request.modelFile.name} crashed while loading before; using CPU")
            val limit = inspectContext(planned.modelFile)
            val fallback = minOf(DEFAULT_CONTEXT_TOKENS, limit?.maxTokens ?: DEFAULT_CONTEXT_TOKENS)
            val selected = chooseContext(planned, limit, fallback)
            val selectedRequest = planned.copy(maxNumTokens = selected)
            try {
                installEngine(selectedRequest)
            } catch (failure: Exception) {
                if (failure is CancellationException || planned.contextMemory == null ||
                    selected <= fallback || ModelVisionSupport.isVisionEncoderError(failure)
                ) throw failure
                TinyLog.w(TAG, "Context $selected failed on ${planned.backend}, retrying at $fallback", failure)
                installEngine(planned.copy(maxNumTokens = fallback))
            }
        }
    }

    private fun inspectContext(file: File): ContextLimit? {
        val stamp = ModelFileStamp(file.absolutePath, file.length(), file.lastModified())
        cachedContext?.takeIf { it.first == stamp }?.let { return it.second }
        return try {
            ModelInfo.from(stamp.path).use { info ->
                val maxTokens = info.maxContextTokens().takeIf { it > 0 } ?: return null
                ContextLimit(maxTokens, info.isDynamicContext()).also { cachedContext = stamp to it }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            TinyLog.w(TAG, "Could not inspect context for ${file.name}", failure)
            null
        }
    }

    private fun chooseContext(request: RuntimeInitRequest, limit: ContextLimit?, fallback: Int): Int {
        val memory = request.contextMemory
        if (memory == null) return minOf(request.maxNumTokens, limit?.maxTokens ?: fallback)
        if (limit == null || !limit.dynamic || memory.lowMemory) return fallback

        val weightsAndBaseline = MemoryUtils.requiredBytesForModel(request.modelFile)
        val headroom = maxOf(memory.thresholdBytes, OS_HEADROOM_BYTES)
        val visionOverhead = if (request.enableVision) VISION_OVERHEAD_BYTES else 0L
        val extraBytes = (memory.availableBytes - weightsAndBaseline - headroom - visionOverhead)
            .coerceAtLeast(0)
        val affordable = DEFAULT_CONTEXT_TOKENS + extraBytes / EXTRA_BYTES_PER_TOKEN
        val cap = minOf(limit.maxTokens, MAX_AUTOMATIC_CONTEXT)
        return CONTEXT_TIERS.asSequence()
            .map { minOf(it, cap) }
            .first { it <= affordable }
    }

    private suspend fun installEngine(request: RuntimeInitRequest) {
        currentCoroutineContext().ensureActive()
        val created = guardFor(request).attempt(request) { createEngine(request) }
        try {
            currentCoroutineContext().ensureActive()
        } catch (cancellation: CancellationException) {
            created.closeQuietly()
            throw cancellation
        }
        // Swap only after successful initialization. Keep the handle reachable
        // even if coroutine cancellation wins before withContext returns.
        val old = engine
        engine = created
        activeRequest = request
        old?.closeQuietly()
    }

    override fun createSession(request: SessionRequest): ChatSession {
        val current = engine ?: throw InferenceException(InferenceError.NoModelLoaded)
        return ConversationSession.create(
            engine = current,
            systemInstruction = request.systemInstruction,
            history = request.history,
            sampler = request.sampler,
            maxContextTokens = request.maxContextTokens,
            priorSummary = request.priorSummary,
            tools = request.tools.map { tool(OpenApiChatTool(it)) },
            thinkingMode = request.thinkingMode,
            maxOutputTokens = request.maxOutputTokens,
            pendingInputTokens = request.pendingInputTokens,
            toolSchemaTokens = request.tools.sumOf { tool ->
                maxOf(SessionBudget.TOOL_TOKEN_OVERHEAD, SessionBudget.promptTokens(tool.spec.toJson().toString(), 0))
            }
        )
    }

    override suspend fun reloadWithoutVision(): Boolean {
        val config = activeRequest ?: return false
        if (!config.enableVision) return false
        return try {
            TinyLog.w(TAG, "Reloading ${config.modelFile.name} without vision (self-heal)")
            withContext(dispatchers.io) {
                installEngine(config.copy(enableVision = false))
            }
            true
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            TinyLog.w(TAG, "Reload without vision failed: ${throwable.message}")
            false
        }
    }

    override suspend fun close() {
        withContext(dispatchers.io) {
            engine?.closeQuietly()
            engine = null
            activeRequest = null
        }
    }

    /**
     * Build + initialize an engine for one backend attempt. Throws on failure;
     * a half-initialized engine is closed before rethrowing so no native
     * memory leaks on failed loads.
     */
    private fun createEngine(request: RuntimeInitRequest): Engine {
        val backend = when (request.backend) {
            BackendPreference.CPU -> Backend.CPU()
            BackendPreference.GPU, BackendPreference.AUTO -> Backend.GPU()
        }
        // The vision backend follows the tried backend so GPU→CPU fallback
        // covers vision too. Without vision slots the native vision executor
        // stays null and any image part fails with "Vision executor should
        // not be null… Status code 3".
        val engine = Engine(
            EngineConfig(
                modelPath = request.modelFile.absolutePath,
                backend = backend,
                visionBackend = if (request.enableVision) backend else null,
                maxNumTokens = request.maxNumTokens,
                maxNumImages = if (request.enableVision) MAX_IMAGES else null,
                cacheDir = request.cacheDir.absolutePath
            )
        )
        try {
            engine.initialize()
        } catch (cancellation: CancellationException) {
            engine.closeQuietly()
            throw cancellation
        } catch (throwable: Throwable) {
            engine.closeQuietly()
            throw throwable
        }
        return engine
    }

    private fun guardFor(request: RuntimeInitRequest) = NativeLoadGuard(request.cacheDir, DEFAULT_CONTEXT_TOKENS)

    private fun Engine.closeQuietly() {
        try {
            close()
        } catch (throwable: Throwable) {
            TinyLog.w(TAG, "Error closing engine: ${throwable.message}")
        }
    }

    private data class ModelFileStamp(val path: String, val size: Long, val modified: Long)

    private data class ContextLimit(val maxTokens: Int, val dynamic: Boolean)

    companion object {
        private const val TAG = "LitertLmRuntime"
        private const val DEFAULT_CONTEXT_TOKENS = InferenceSettings.DEFAULT_CONTEXT_TOKENS
        private const val MAX_AUTOMATIC_CONTEXT = 16_384
        private val CONTEXT_TIERS = intArrayOf(MAX_AUTOMATIC_CONTEXT, 8192, 4096, DEFAULT_CONTEXT_TOKENS)

        // LiteRT-LM doesn't expose per-token allocation. Budget extra tokens
        // conservatively above the existing 2048-token model load estimate.
        private const val EXTRA_BYTES_PER_TOKEN = 512L * 1024
        private const val OS_HEADROOM_BYTES = 512L * 1024 * 1024
        private const val VISION_OVERHEAD_BYTES = 256L * 1024 * 1024

        /**
         * Images the live engine accepts. Covers several photo turns in one
         * history; each photo also costs [SessionBudget.IMAGE_TOKEN_COST]
         * context tokens, so the trim logic keeps this bounded.
         */
        const val MAX_IMAGES = 4
    }
}
