package com.ai.tinymodels.core.imagegen

import kotlin.math.exp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal enum class ImageSafetyVerdict { ALLOW, BLOCK, UNAVAILABLE }

/** Marqo labels in the exported model: [NSFW, SFW]. Input is two raw logits, not probabilities. */
internal fun imageSafetyVerdict(logits: FloatArray): ImageSafetyVerdict {
    if (logits.size != 2 || logits.any { !it.isFinite() }) return ImageSafetyVerdict.UNAVAILABLE
    val delta = logits[0].toDouble() - logits[1].toDouble()
    return if (1.0 / (1.0 + exp(-delta)) >= 0.5) ImageSafetyVerdict.BLOCK else ImageSafetyVerdict.ALLOW
}

/** Fail closed: initialization, decoding, runtime errors and uncertain output never publish a PNG. */
internal suspend fun requirePublishableOutput(classify: () -> ImageSafetyVerdict) {
    currentCoroutineContext().ensureActive()
    val verdict = try {
        classify()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: LinkageError) {
        ImageSafetyVerdict.UNAVAILABLE
    } catch (_: Exception) {
        ImageSafetyVerdict.UNAVAILABLE
    }
    currentCoroutineContext().ensureActive()
    when (verdict) {
        ImageSafetyVerdict.ALLOW -> Unit
        ImageSafetyVerdict.BLOCK -> throw ImageGenerationError.OutputBlocked()
        ImageSafetyVerdict.UNAVAILABLE -> throw ImageGenerationError.SafetyUnavailable()
    }
}
