package com.ai.tinymodels.core.imagegen

internal object ImageAccelerationPolicy {
    fun attemptGpu(compiled: Boolean, hasVulkan12: Boolean, preferVulkan: Boolean, benchmark: Boolean): Boolean =
        compiled && hasVulkan12 && preferVulkan && !benchmark

    /** GPU should be faster than CPU; still allow two minutes for driver warm-up. */
    fun gpuDeadlineMs(cpuDeadlineMs: Long): Long =
        (cpuDeadlineMs / 2).coerceIn(120_000L, 30 * 60_000L)

    /** Restart only a recoverable native failure, not cancellation, validation, safety, storage or busy. */
    fun mayRetryOnCpu(backend: ImageBackendType, error: Throwable): Boolean =
        backend == ImageBackendType.SDCPP_VULKAN && when (error) {
            is ImageGenerationError.LowRam, is ImageGenerationError.InvalidModel,
            is ImageGenerationError.BackendUnavailable -> true
            is ImageGenerationError.NativeFailed -> error.code != ImageGenerationError.BUSY
            else -> false
        }
}
