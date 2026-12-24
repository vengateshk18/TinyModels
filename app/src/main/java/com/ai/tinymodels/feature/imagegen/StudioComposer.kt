package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.ImageGenerationRequest
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import kotlin.math.abs
import kotlin.random.Random

/** Step presets inside the model's validated range. Guidance and size stay at the model defaults. */
internal enum class StudioQuality { FAST, BALANCED, DETAILED }

internal fun studioSteps(model: ImageModelManifest, quality: StudioQuality): Int = when (quality) {
    StudioQuality.FAST -> model.minSteps
    StudioQuality.BALANCED -> model.defaultSteps
    StudioQuality.DETAILED -> model.maxSteps
}

/** Empty when the model only has one valid step count, so the editor hides the control. */
internal fun studioQualityOptions(model: ImageModelManifest): List<StudioQuality> {
    val balanced = studioSteps(model, StudioQuality.BALANCED)
    val options = StudioQuality.entries.filter {
        it == StudioQuality.BALANCED || studioSteps(model, it) != balanced
    }
    return options.takeIf { it.size > 1 }.orEmpty()
}

internal fun studioQualityFor(model: ImageModelManifest, steps: Int): StudioQuality =
    studioQualityOptions(model).minWithOrNull(
        compareBy<StudioQuality> { abs(studioSteps(model, it) - steps) }
            .thenBy { if (it == StudioQuality.BALANCED) 0 else 1 },
    ) ?: StudioQuality.BALANCED

/** Long enough for a slow phone, but never endless. Guidance runs the model twice for every step. */
internal fun studioTimeLimitMs(request: ImageGenerationRequest): Long {
    val runs = request.steps * if (request.guidanceScale > 1f) 2 else 1
    val size = request.width * request.height / (512f * 512f)
    return 5 * 60_000L + (runs * size * 60_000L).toLong().coerceAtMost(115 * 60_000L)
}

/** Diffusion text encoders understand English best, so modifiers are never translated. */
internal enum class StudioStyle(val modifiers: String) {
    NONE(""),
    PHOTO("photograph, natural light, sharp focus, highly detailed"),
    CINEMATIC("cinematic still, dramatic lighting, shallow depth of field, film grain"),
    ANIME("anime style, clean line art, vibrant colors, cel shading"),
    DIGITAL_ART("digital painting, concept art, rich colors, intricate detail"),
    WATERCOLOR("watercolor painting, soft washes, paper texture, delicate brush strokes"),
    RENDER_3D("3d render, soft studio lighting, smooth materials, octane render"),
}

internal const val STUDIO_PROMPT_LIMIT = 4096

/** Appends the style once. A prompt that would overflow the limit is sent unchanged. */
internal fun studioStyledPrompt(prompt: String, style: StudioStyle): String {
    val base = prompt.trim()
    if (base.isEmpty() || style == StudioStyle.NONE || base.endsWith(style.modifiers)) return base
    val styled = base.trimEnd(',', '.', ';', ':', ' ') + ", " + style.modifiers
    return if (styled.length <= STUDIO_PROMPT_LIMIT) styled else base
}

/** English on purpose: see [StudioStyle]. */
internal val STUDIO_PROMPT_IDEAS = listOf(
    "A cozy cabin in a snowy pine forest at dusk, warm light in the windows",
    "A red fox curled up in autumn leaves, soft morning mist",
    "A lighthouse on a rocky cliff during a storm, crashing waves",
    "A bowl of ramen with steam rising, top-down view, wooden table",
    "A tiny astronaut exploring a garden of giant mushrooms",
    "A quiet Kyoto street in the rain at night, glowing lanterns",
    "A sailboat on a calm turquoise sea under a pastel sunset",
    "A vintage bicycle leaning against a flower-covered wall",
    "A hot air balloon festival over green rolling hills",
    "An owl perched on a mossy branch under a full moon",
    "A futuristic city skyline with floating gardens at sunrise",
    "A cup of coffee beside an open book on a rainy windowsill",
)

/**
 * The exact request a tap on Create sends. A benchmark ignores the draft, style and quality so
 * results stay comparable across runs and devices. An out-of-range seed becomes -1, which the
 * session rejects before any native work starts.
 */
internal fun studioRequest(
    model: ImageModelManifest,
    prompt: String,
    seedText: String,
    quality: StudioQuality,
    style: StudioStyle,
    benchmark: Boolean,
    random: Random = Random.Default,
): ImageGenerationRequest = ImageGenerationRequest(
    prompt = if (benchmark) ImageGenerationViewModel.BENCHMARK_PROMPT else studioStyledPrompt(prompt, style),
    width = model.defaultWidth,
    height = model.defaultHeight,
    sampler = model.defaultSampler,
    steps = if (benchmark) model.defaultSteps else studioSteps(model, quality),
    guidanceScale = model.defaultGuidance,
    seed = when {
        benchmark -> 42L
        seedText.isEmpty() -> random.nextInt(Int.MAX_VALUE).toLong()
        else -> seedText.toLongOrNull()?.takeIf { it in 0L..Int.MAX_VALUE.toLong() } ?: -1L
    },
)
