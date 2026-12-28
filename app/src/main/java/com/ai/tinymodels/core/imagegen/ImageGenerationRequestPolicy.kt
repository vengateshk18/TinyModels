package com.ai.tinymodels.core.imagegen

data class ImageGenerationRequest(
    val prompt: String,
    val negativePrompt: String = "",
    val width: Int = 512,
    val height: Int = 512,
    val steps: Int = 20,
    val guidanceScale: Float = 7f,
    val seed: Long = 0L,
    val sampler: String = "euler_a",
    /** How noise is spread over the steps. */
    val scheduler: String = "discrete",
    /** 0 keeps the model's own choice. */
    val clipSkip: Int = 0,
    /** Turns the finished picture into pixels part by part: slower, but needs much less memory. */
    val tiledDecode: Boolean = false,
    val startImage: StartImage? = null,
)

/** A picture to change instead of starting from noise. [pixels] are red, green, blue bytes in the request's size. */
class StartImage(val pixels: ByteArray, /** 1 ignores the picture, near 0 barely changes it. */ val strength: Float)

/** Pictures larger than the model's own size need this much memory in total. */
private const val LARGE_PICTURE_RAM_MB = 10_240

/** Samplers that give good pictures with this kind of model, its own first. */
val ImageModelManifest.samplers: List<String>
    get() = if (requiresGuidanceOne) listOf(defaultSampler) else (listOf(defaultSampler) + "euler_a" + "euler" + "dpm++2m" + "dpm++2m_sde").distinct()
val ImageModelManifest.schedulers: List<String>
    get() = if (requiresGuidanceOne) listOf("discrete") else listOf("discrete", "karras")

/** Distilled models only work with the steps they were made for; the others can be pushed further. */
val ImageModelManifest.stepRange: IntRange
    get() = if (requiresGuidanceOne) minSteps..maxSteps else minOf(minSteps, 8)..maxOf(maxSteps, 50)

/** A one-step model has no later steps in which a picture could be changed. */
val ImageModelManifest.supportsStartImage: Boolean get() = maxSteps > 1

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
        !request.guidanceScale.isFinite() || request.sampler !in manifest.samplers ||
        request.scheduler !in manifest.schedulers || request.clipSkip !in 0..2
    ) return ClampResult.Blocked(RequestIssue.INVALID_REQUEST)

    if (request.width !in 64..1024 || request.height !in 64..1024) {
        return ClampResult.Blocked(RequestIssue.UNSUPPORTED_SIZE)
    }
    val width = request.width / 64 * 64
    val height = request.height / 64 * 64
    request.startImage?.let { start ->
        if (!manifest.supportsStartImage || !(start.strength > 0f && start.strength <= 1f) ||
            start.pixels.size != width * height * 3
        ) return ClampResult.Blocked(RequestIssue.INVALID_REQUEST)
    }

    if (width > manifest.defaultWidth || height > manifest.defaultHeight) {
        val longer = maxOf(width, height)
        val requiredRam = when {
            width == height -> manifest.highResolutionRamMb[width]
            // Half as much again in one direction, for models that refine over several steps.
            manifest.maxSteps > 1 && longer * 2 <= manifest.defaultWidth * 3 &&
                minOf(width, height) <= manifest.defaultWidth -> maxOf(LARGE_PICTURE_RAM_MB, manifest.minRamMb)
            else -> null
        }
        if (requiredRam == null) return ClampResult.Blocked(RequestIssue.UNSUPPORTED_SIZE)
        if (deviceRamMb < requiredRam) return ClampResult.Blocked(RequestIssue.LOW_RAM)
    }

    val steps = request.steps.coerceIn(manifest.stepRange)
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
