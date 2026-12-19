package com.ai.tinymodels.core.imagegen

import kotlinx.coroutines.flow.Flow
import java.io.File

enum class ImageBackendType { SDCPP_CPU, SDCPP_OPENCL, SDCPP_VULKAN, FAKE }

data class ImageGenerationProgress(
    val step: Int,
    val totalSteps: Int,
    val elapsedMs: Long,
    /** Set only by the engine on success. The caller adopts this private temporary PNG. */
    val outputPng: File? = null,
)

sealed class ImageGenerationError : Exception() {
    class LowRam : ImageGenerationError()
    class LowStorage : ImageGenerationError()
    class InvalidModel : ImageGenerationError()
    class Rejected(val reason: RequestIssue) : ImageGenerationError()
    class AdjustmentRequired(val adjusted: ClampResult.Ready) : ImageGenerationError()
    class BackendUnavailable : ImageGenerationError()
    class OutputBlocked : ImageGenerationError()
    class SafetyUnavailable : ImageGenerationError()
    class Cancelled : ImageGenerationError()
    data class NativeFailed(val code: Int) : ImageGenerationError()

    companion object {
        const val BUSY = -1
        const val FAILED = -2
    }
}

interface ImageGenerationBackend {
    val type: ImageBackendType
    suspend fun load(manifest: ImageModelManifest, modelDir: File)

    /** Must not complete (even on cancellation) until native writes and callbacks have stopped. */
    fun generate(request: ImageGenerationRequest, outputPng: File): Flow<ImageGenerationProgress>

    /** Nonblocking, thread-safe signal, safe before the first step and after the last. */
    fun cancel()
    suspend fun close()
}

/** Production implementations must reserve the same process-wide runtime as chat and App Server. */
interface ImageRuntimeReservation {
    suspend fun tryAcquire(owner: Any): Boolean
    suspend fun release(owner: Any)
}
