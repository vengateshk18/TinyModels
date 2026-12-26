package com.ai.tinymodels.core.inference.runtime

import com.ai.tinymodels.core.inference.gguf.GgufDiagnostics
import com.ai.tinymodels.domain.model.ModelFormat
import java.io.File
import kotlinx.coroutines.CancellationException

/**
 * The app's GGUF runtime. Models run on [own], our build of llama.cpp. [bundled], the older prebuilt
 * library, is the backup when [own] cannot load a file.
 */
internal class GgufEngineSelector(
    private val own: LlamaRuntime,
    private val bundled: GgufRuntime,
    private val architectureOf: (File) -> String?
) : ModelRuntime {
    @Volatile private var active: ModelRuntime? = null

    override val format = ModelFormat.GGUF
    override val supportsToolCalling = true
    override val acceptsSampler: Boolean get() = (active ?: own).acceptsSampler
    override val isInitialized: Boolean get() = active?.isInitialized == true
    override val holdsNativeResources: Boolean get() = own.holdsNativeResources || bundled.holdsNativeResources
    override fun extractedMaxTokens(): Int? = active?.extractedMaxTokens()

    override fun detectVisionSupport(modelFile: File): Boolean = own.detectVisionSupport(modelFile)

    override suspend fun initialize(request: RuntimeInitRequest) {
        val guard = NativeLoadGuard(File(request.cacheDir, GUARD_DIR).apply { mkdirs() }, request.maxNumTokens)
        val order = when {
            // The bundled engine crashes the app on these, so it is never tried.
            !bundledCanRun(request.modelFile) -> listOf(own)
            guard.crashedBefore(request) -> listOf(bundled)
            else -> listOf(own, bundled)
        }
        for (runtime in order) {
            if (active !== runtime) active?.close()
            active = null
            try {
                if (runtime === own) {
                    guard.markStarted(request)
                    try { own.initialize(request) } finally { guard.markReturned() }
                } else {
                    runtime.initialize(request)
                }
                active = runtime
                return
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                if (runtime === order.last() || (failure !is Exception && failure !is LinkageError)) throw failure
                ggufLog("load: own engine failed (${failure.message}); trying the bundled one")
            }
        }
    }

    override fun createSession(request: SessionRequest): ChatSession = (active ?: own).createSession(request)

    override suspend fun reloadWithoutVision(): Boolean = active?.reloadWithoutVision() == true

    override suspend fun close() {
        active = null
        try {
            if (own.holdsNativeResources) own.close()
        } finally {
            // Closing an engine that was never used would load its library for nothing.
            if (bundled.holdsNativeResources) bundled.close()
        }
    }

    private fun bundledCanRun(file: File) = GgufDiagnostics.bundledRuntimeUnsupportedReason(architectureOf(file)) == null

    companion object {
        const val GUARD_DIR = "llama-engine"
    }
}
