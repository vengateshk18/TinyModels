package com.ai.tinymodels.core.imagegen

import com.ai.tinymodels.domain.model.ImageModelFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CancellationException

internal val checkpoint = ImageModelFile(
    name = "tiny-q8.gguf",
    sizeBytes = 3L,
    sha256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", // abc
    role = ImageFileRole.CHECKPOINT,
)

internal fun testManifest() = ImageModelManifest(
    id = "tiny-q8",
    displayNameRes = 1,
    family = ImageModelFamily.SD15_TINY,
    license = "Test license",
    files = listOf(checkpoint),
    defaultWidth = 512,
    defaultHeight = 512,
    minSteps = 2,
    maxSteps = 40,
    defaultSteps = 20,
    defaultGuidance = 7f,
    requiresGuidanceOne = false,
    minRamMb = 3072,
)

internal fun TemporaryFolder.modelDir(): File =
    newFolder("tiny-q8").also { File(it, checkpoint.name).writeText("abc") }

class ImageModelManifestTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun manifestRejectsMissingLicenseAndBadSizes() {
        val m = testManifest()
        assertTrue(m.validate().isSuccess)
        listOf(
            m.copy(license = " \n"), m.copy(defaultWidth = 500), m.copy(defaultHeight = 0),
            m.copy(maxSteps = 1), m.copy(defaultSteps = 41), m.copy(minSteps = -1),
            m.copy(defaultGuidance = Float.NaN), m.copy(minRamMb = 0),
            m.copy(id = "../tiny"), m.copy(family = ImageModelFamily.SDXS),
        ).forEach { assertTrue(it.toString(), it.validate().isFailure) }
    }

    @Test fun onlyUniqueLocalBasenamesAndExpectedRolesAreAllowed() {
        val m = testManifest()
        fun rejected(vararg files: ImageModelFile) =
            assertTrue(m.copy(files = files.toList()).validate().isFailure)
        listOf(
            "../m.gguf", "/m.gguf", "C:\\m.gguf", "a/b.gguf", "foo\u0000.gguf",
            ".hidden.gguf", "model.bin", "m.gguf ", "%2e%2e.gguf",
        ).forEach { rejected(checkpoint.copy(name = it)) }
        rejected()
        rejected(checkpoint.copy(role = ImageFileRole.CLIP))
        rejected(checkpoint, checkpoint.copy(name = "second.gguf"))
        rejected(checkpoint, checkpoint.copy(name = "TINY-Q8.gguf", role = ImageFileRole.VAE))
        val vae = checkpoint.copy(name = "decoder.safetensors", role = ImageFileRole.VAE)
        assertTrue(m.copy(files = listOf(checkpoint, vae)).validate().isSuccess)
    }

    @Test fun sizeAndHashAreMandatoryAndBounded() {
        val m = testManifest()
        listOf(
            checkpoint.copy(sizeBytes = 0), checkpoint.copy(sizeBytes = Long.MAX_VALUE),
            checkpoint.copy(sha256 = "abc"), checkpoint.copy(sha256 = "z".repeat(64)),
            checkpoint.copy(downloadUrl = "http://example.com/m.gguf"),
            checkpoint.copy(downloadUrl = "https://alice:pass@example.com/m.gguf"),
        ).forEach { assertTrue(m.copy(files = listOf(it)).validate().isFailure) }
        assertEquals(3L + 500L * 1024 * 1024, m.requiredFreeBytes())
    }

    @Test fun verifyingAWeightHonoursCancellationBetweenChunks() {
        val dir = folder.modelDir()
        val bytes = 384 * 1024
        File(dir, checkpoint.name).writeBytes(ByteArray(bytes))
        val manifest = testManifest().copy(files = listOf(checkpoint.copy(sizeBytes = bytes.toLong())))
        var checks = 0
        val cancellation = runCatching {
            manifest.verifyFiles(dir) {
                if (++checks == 2) throw CancellationException("stop")
            }
        }.exceptionOrNull()
        assertTrue(cancellation is CancellationException)
        assertEquals(2, checks)
    }

    @Test fun localModelMustMatchSizeDigestAndNotBeASymlink() {
        val m = testManifest()
        val dir = folder.modelDir()
        val file = File(dir, checkpoint.name)
        assertTrue(m.verifyFiles(dir).isSuccess)
        file.writeText("abcd")
        assertTrue(m.verifyFiles(dir).isFailure)
        file.writeText("cba")
        assertTrue(m.verifyFiles(dir).isFailure)
        file.delete()
        assertTrue(m.verifyFiles(dir).isFailure)
        val other = folder.newFile().also { it.writeText("abc") }
        Files.createSymbolicLink(file.toPath(), other.toPath())
        assertTrue(m.verifyFiles(dir).isFailure)
    }
}
