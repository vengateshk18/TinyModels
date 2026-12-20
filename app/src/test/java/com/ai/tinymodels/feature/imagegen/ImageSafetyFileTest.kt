package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.isVerifiedSafetyFile
import com.ai.tinymodels.core.imagegen.publishVerifiedSafetyFile
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImageSafetyFileTest {
    @get:Rule val folder = TemporaryFolder()
    private val expectedDigest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    @Test fun missingTruncatedOversizedAndSameSizeCorruptFilesAreRejected() {
        val file = folder.root.resolve("safety.onnx")
        assertFalse(isVerifiedSafetyFile(file, 3L, expectedDigest))
        for (wrong in listOf("ab", "abcd", "xyz")) {
            file.writeText(wrong)
            assertFalse(isVerifiedSafetyFile(file, 3L, expectedDigest))
        }
        file.writeText("abc")
        assertTrue(isVerifiedSafetyFile(file, 3L, expectedDigest))
    }

    @Test fun onlyTheVerifiedDownloadReplacesTheFinalFile() = runTest {
        val final = folder.newFile("safety.onnx").apply { writeText("old") }
        val partial = folder.newFile("safety.part").apply { writeText("xyz") }
        assertTrue(runCatching { publishVerifiedSafetyFile(partial, final, 3L, expectedDigest) {} }.exceptionOrNull() is IOException)
        assertFalse(partial.exists())
        assertEquals("old", final.readText())
        partial.writeText("abc")
        publishVerifiedSafetyFile(partial, final, 3L, expectedDigest) {}
        assertFalse(partial.exists())
        assertTrue(isVerifiedSafetyFile(final, 3L, expectedDigest))
    }

    @Test fun cancelledDownloadIsNotPublished() = runTest {
        val final = folder.root.resolve("safety.onnx")
        val partial = folder.newFile("safety.part").apply { writeText("abc") }
        val failure = runCatching {
            publishVerifiedSafetyFile(partial, final, 3L, expectedDigest) { throw CancellationException() }
        }.exceptionOrNull()
        assertTrue(failure is CancellationException)
        assertFalse(final.exists())
        assertTrue(partial.exists())
    }
}
