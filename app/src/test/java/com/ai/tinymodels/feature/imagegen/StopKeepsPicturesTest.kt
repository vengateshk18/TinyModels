package com.ai.tinymodels.feature.imagegen

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StopKeepsPicturesTest {
    /** The same shape as the service: a run in its own context that returns what it has when a picture fails. */
    private suspend fun run(pictures: Int, stopAt: Int): List<Int> = withContext(Dispatchers.Default) {
        val saved = mutableListOf<Int>()
        try {
            repeat(pictures) { index ->
                onePicture(limitMs = 60_000) { job ->
                    if (index + 1 == stopAt) {
                        job.cancel()
                        awaitCancellation()
                    }
                }
                saved += index + 1
            }
            saved
        } catch (stopped: Exception) {
            saved.ifEmpty { throw stopped }
        }
    }

    @Test fun stoppingTheThirdPictureOfFourKeepsTheFirstTwo() = runTest {
        assertEquals(listOf(1, 2), run(pictures = 4, stopAt = 3))
    }

    @Test fun stoppingTheFirstPictureCancelsTheRun() = runTest {
        assertTrue(runCatching { run(pictures = 4, stopAt = 1) }.exceptionOrNull() is CancellationException)
    }
}
