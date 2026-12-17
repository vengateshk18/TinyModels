package com.ai.tinymodels.core.imagegen

import com.ai.tinymodels.domain.model.ImageModelFamily

data class ImageGenerationRequest(
    val prompt: String,
    val negativePrompt: String = "",
    val width: Int = 512,
    val height: Int = 512,
    val steps: Int = 20,
    val guidanceScale: Float = 7f,
    val seed: Long = 0L,
    val sampler: String = "euler_a",
)

enum class RequestIssue {
    LOW_RAM, UNSUPPORTED_SIZE, INVALID_MODEL, INVALID_REQUEST,
    ONE_STEP_MODEL, SIZE, STEPS, GUIDANCE,
}

sealed interface ClampResult {
    data class Ready(
        val request: ImageGenerationRequest,
        val notes: Set<RequestIssue> = emptySet(),
    ) : ClampResult

    data class Blocked(val reason: RequestIssue) : ClampResult
}

fun clampRequest(
    request: ImageGenerationRequest,
    manifest: ImageModelManifest,
    deviceRamMb: Int,
): ClampResult {
    if (manifest.validate().isFailure) return ClampResult.Blocked(RequestIssue.INVALID_MODEL)
    if (deviceRamMb < manifest.minRamMb) return ClampResult.Blocked(RequestIssue.LOW_RAM)
    if (request.prompt.isBlank() || request.prompt.length > 4096 || request.negativePrompt.length > 4096 ||
        '\u0000' in request.prompt || '\u0000' in request.negativePrompt ||
        !request.guidanceScale.isFinite() || request.sampler != manifest.defaultSampler
    ) return ClampResult.Blocked(RequestIssue.INVALID_REQUEST)

    if (request.width !in 64..1024 || request.height !in 64..1024) {
        return ClampResult.Blocked(RequestIssue.UNSUPPORTED_SIZE)
    }
    val width = request.width / 64 * 64
    val height = request.height / 64 * 64
    if (manifest.family == ImageModelFamily.SD15_LCM &&
        (width != manifest.defaultWidth || height != manifest.defaultHeight)
    ) return ClampResult.Blocked(RequestIssue.UNSUPPORTED_SIZE)

    if (width > manifest.defaultWidth || height > manifest.defaultHeight) {
        val requiredRam = manifest.highResolutionRamMb[width]
        if (width != height || requiredRam == null) return ClampResult.Blocked(RequestIssue.UNSUPPORTED_SIZE)
        if (deviceRamMb < requiredRam) return ClampResult.Blocked(RequestIssue.LOW_RAM)
    }

    val steps = request.steps.coerceIn(manifest.minSteps, manifest.maxSteps)
    val guidance = if (manifest.requiresGuidanceOne) 1f else request.guidanceScale.coerceIn(1f, 20f)
    val notes = buildSet {
        if (width != request.width || height != request.height) add(RequestIssue.SIZE)
        if (manifest.requiresGuidanceOne && manifest.maxSteps == 1) {
            if (steps != request.steps || guidance != request.guidanceScale) add(RequestIssue.ONE_STEP_MODEL)
        } else {
            if (steps != request.steps) add(RequestIssue.STEPS)
            if (guidance != request.guidanceScale) add(RequestIssue.GUIDANCE)
        }
    }
    return ClampResult.Ready(
        request.copy(width = width, height = height, steps = steps, guidanceScale = guidance),
        notes,
    )
}
