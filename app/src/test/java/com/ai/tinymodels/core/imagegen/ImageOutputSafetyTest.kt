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

    @Test fun `the check covers every part of a picture that is not square`() {
        assertEquals(listOf(0 to 0), safetySquares(512, 512))
        assertEquals(listOf(0 to 0, 0 to 256), safetySquares(512, 768))
        assertEquals(listOf(0 to 0, 128 to 0), safetySquares(512, 384))
        assertEquals(listOf(0 to 0, 0 to 256, 0 to 512, 0 to 768), safetySquares(256, 1024))
    }

    @Test fun `one unsafe or unreadable part is enough to hold the picture back`() {
        val (allow, block, unknown) = Triple(ImageSafetyVerdict.ALLOW, ImageSafetyVerdict.BLOCK, ImageSafetyVerdict.UNAVAILABLE)
        assertEquals(allow, combinedVerdict(listOf(allow, allow)))
        assertEquals(block, combinedVerdict(listOf(allow, block)))
        assertEquals(block, combinedVerdict(listOf(unknown, block)))
        assertEquals(unknown, combinedVerdict(listOf(allow, unknown)))
        assertEquals(unknown, combinedVerdict(emptyList()))
    }
}
