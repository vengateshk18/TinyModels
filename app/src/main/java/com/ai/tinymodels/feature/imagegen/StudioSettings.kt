package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.ClampResult
import com.ai.tinymodels.core.imagegen.ImageGenerationRequest
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.core.imagegen.clampRequest
import com.ai.tinymodels.core.imagegen.samplers
import com.ai.tinymodels.core.imagegen.schedulers
import com.ai.tinymodels.core.imagegen.stepRange

/** The picture's shape, relative to the size the model was trained on. */
internal enum class StudioShape(val widthQuarters: Int, val heightQuarters: Int, val label: String) {
    SQUARE(4, 4, "1:1"), PORTRAIT(3, 4, "3:4"), LANDSCAPE(4, 3, "4:3"), TALL(4, 6, "2:3"), WIDE(6, 4, "3:2");

    val large: Boolean get() = widthQuarters > 4 || heightQuarters > 4

    fun size(model: ImageModelManifest): Pair<Int, Int> =
        model.defaultWidth * widthQuarters / 4 / 64 * 64 to model.defaultHeight * heightQuarters / 4 / 64 * 64
}

internal const val MAX_GUIDANCE = 15f

/** Everything beyond prompt, style and quality. Null means the model's own value. */
internal data class StudioSettings(
    val negative: String = "",
    val shape: StudioShape = StudioShape.SQUARE,
    val count: Int = 1,
    val steps: Int? = null,
    val guidance: Float? = null,
    val sampler: String? = null,
    val karras: Boolean = false,
    val clipSkip: Int = 0,
    val lowMemory: Boolean = false,
    /** How far a start picture may change. */
    val strength: Float = .6f,
) {
    /** What the model cannot use falls back to its own value, so switching models never breaks a request. */
    fun applyTo(request: ImageGenerationRequest, model: ImageModelManifest): ImageGenerationRequest {
        val guidance = guidanceFor(model)
        val (width, height) = shape.size(model)
        return request.copy(
            negativePrompt = if (usesNegative(model, guidance)) negative.trim() else "",
            width = width,
            height = height,
            steps = steps?.coerceIn(model.stepRange) ?: request.steps,
            guidanceScale = guidance,
            sampler = sampler?.takeIf { it in model.samplers } ?: model.defaultSampler,
            scheduler = if (karras && "karras" in model.schedulers) "karras" else "discrete",
            clipSkip = clipSkip,
            tiledDecode = lowMemory || shape.large,
        )
    }

    fun guidanceFor(model: ImageModelManifest): Float =
        if (model.requiresGuidanceOne) 1f else guidance?.coerceIn(1f, MAX_GUIDANCE) ?: model.defaultGuidance

    /** How many settings differ from this model's own. Ones it ignores do not count. */
    fun changes(model: ImageModelManifest): Int = listOf(
        negative.isNotBlank() && usesNegative(model, guidanceFor(model)),
        shape != StudioShape.SQUARE,
        steps != null && !model.requiresGuidanceOne && steps != model.defaultSteps,
        guidanceFor(model) != model.defaultGuidance,
        // The noise schedule belongs to the sampler and is shown with it.
        (sampler != null && sampler in model.samplers && sampler != model.defaultSampler) || (karras && "karras" in model.schedulers),
        clipSkip != 0,
        lowMemory,
    ).count { it }
}

/** The settings that made this picture, to continue from it. */
internal fun ImageGenerationRequest.studioSettings(model: ImageModelManifest) = StudioSettings(
    negative = negativePrompt,
    shape = StudioShape.entries.firstOrNull { it.size(model) == width to height } ?: StudioShape.SQUARE,
    steps = steps.takeIf { made -> studioQualityOptions(model).none { studioSteps(model, it) == made } && made != model.defaultSteps },
    guidance = guidanceScale.takeIf { it != model.defaultGuidance },
    sampler = sampler.takeIf { it != model.defaultSampler },
    karras = scheduler == "karras",
    clipSkip = clipSkip,
    lowMemory = tiledDecode && width <= model.defaultWidth && height <= model.defaultHeight,
)

/** The engine only looks at what to avoid while it is guided more strongly than 1. */
internal fun usesNegative(model: ImageModelManifest, guidance: Float): Boolean = !model.requiresGuidanceOne && guidance > 1f

internal fun studioShapes(model: ImageModelManifest, deviceRamMb: Int): List<StudioShape> = StudioShape.entries.filter {
    val request = StudioSettings(shape = it).applyTo(
        ImageGenerationRequest("x", steps = model.defaultSteps, guidanceScale = model.defaultGuidance, sampler = model.defaultSampler), model
    )
    clampRequest(request, model, deviceRamMb) == ClampResult.Ready(request)
}

/** Long enough for a slow phone, but never endless. Guidance runs the model twice for every step. */
internal fun studioTimeLimitMs(request: ImageGenerationRequest): Long {
    val runs = request.steps * if (request.guidanceScale > 1f) 2 else 1
    val size = request.width * request.height / (512f * 512f)
    return 5 * 60_000L + (runs * size * 60_000L).toLong().coerceAtMost(115 * 60_000L)
}

/** The part of a photo that is kept. */
internal data class CropBox(val left: Int, val top: Int, val width: Int, val height: Int)

internal fun centerCrop(width: Int, height: Int, targetWidth: Int, targetHeight: Int): CropBox {
    val tooWide = width.toLong() * targetHeight > height.toLong() * targetWidth
    val keptWidth = if (tooWide) (height.toLong() * targetWidth / targetHeight).toInt().coerceAtLeast(1) else width
    val keptHeight = if (tooWide) height else (width.toLong() * targetHeight / targetWidth).toInt().coerceAtLeast(1)
    return CropBox((width - keptWidth) / 2, (height - keptHeight) / 2, keptWidth, keptHeight)
}

internal fun rgbBytes(argb: IntArray): ByteArray = ByteArray(argb.size * 3).also { out ->
    argb.forEachIndexed { index, color ->
        out[index * 3] = (color shr 16).toByte()
        out[index * 3 + 1] = (color shr 8).toByte()
        out[index * 3 + 2] = color.toByte()
    }
}
