package com.ai.tinymodels.core.imagegen

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageOutputSafetyTest {
    @Test fun onlyFiniteTwoClassScoresCanApprove() {
        assertEquals(ImageSafetyVerdict.ALLOW, imageSafetyVerdict(floatArrayOf(-5f, 5f)))
        assertEquals(ImageSafetyVerdict.BLOCK, imageSafetyVerdict(floatArrayOf(5f, -5f)))
        assertEquals(ImageSafetyVerdict.BLOCK, imageSafetyVerdict(floatArrayOf(1f, 1f)))
        assertEquals(ImageSafetyVerdict.UNAVAILABLE, imageSafetyVerdict(floatArrayOf(Float.NaN, 0f)))
        assertEquals(ImageSafetyVerdict.UNAVAILABLE, imageSafetyVerdict(floatArrayOf(Float.POSITIVE_INFINITY, 0f)))
        assertEquals(ImageSafetyVerdict.UNAVAILABLE, imageSafetyVerdict(FloatArray(0)))
    }

    @Test fun blockedAndUnavailableOutputCannotReachPublication() = runTest {
        requirePublishableOutput { ImageSafetyVerdict.ALLOW }
        assertTrue(runCatching { requirePublishableOutput { ImageSafetyVerdict.BLOCK } }.exceptionOrNull()
            is ImageGenerationError.OutputBlocked)
        assertTrue(runCatching { requirePublishableOutput { ImageSafetyVerdict.UNAVAILABLE } }.exceptionOrNull()
            is ImageGenerationError.SafetyUnavailable)
        assertTrue(runCatching { requirePublishableOutput { error("missing weights") } }.exceptionOrNull()
            is ImageGenerationError.SafetyUnavailable)
        assertTrue(runCatching { requirePublishableOutput { throw UnsatisfiedLinkError() } }.exceptionOrNull()
            is ImageGenerationError.SafetyUnavailable)
        assertTrue(runCatching { requirePublishableOutput { throw CancellationException() } }.exceptionOrNull()
            is CancellationException)
    }
}
