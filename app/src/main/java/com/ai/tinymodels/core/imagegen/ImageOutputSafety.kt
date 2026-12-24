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

/** Top-left corners of the squares that together cover the whole picture. The classifier only sees squares. */
internal fun safetySquares(width: Int, height: Int): List<Pair<Int, Int>> {
    val side = minOf(width, height)
    fun starts(length: Int): List<Int> {
        val count = (length + side - 1) / side
        return List(count) { if (count == 1) 0 else (length - side) * it / (count - 1) }
    }
    return starts(height).flatMap { top -> starts(width).map { left -> left to top } }
}

/** The strictest answer wins, and no answer is not permission. */
internal fun combinedVerdict(parts: List<ImageSafetyVerdict>): ImageSafetyVerdict = when {
    ImageSafetyVerdict.BLOCK in parts -> ImageSafetyVerdict.BLOCK
    parts.isEmpty() || ImageSafetyVerdict.UNAVAILABLE in parts -> ImageSafetyVerdict.UNAVAILABLE
    else -> ImageSafetyVerdict.ALLOW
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
