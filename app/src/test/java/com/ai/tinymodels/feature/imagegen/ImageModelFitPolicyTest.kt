package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.ImageFileRole
import com.ai.tinymodels.core.imagegen.ImageModelFile
import com.ai.tinymodels.core.imagegen.ImageModelManifest
import com.ai.tinymodels.domain.model.ImageModelFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageModelFitPolicyTest {
    private val mib = 1024L * 1024
    private val model = ImageModelManifest(
        id = "fit",
        displayNameRes = 1,
        family = ImageModelFamily.SDXS,
        license = "Test license",
        files = listOf(ImageModelFile("image.gguf", 640 * mib, "a".repeat(64), ImageFileRole.CHECKPOINT)),
        defaultWidth = 512, defaultHeight = 512, minSteps = 1, maxSteps = 1,
        defaultSteps = 1, defaultGuidance = 1f, requiresGuidanceOne = true, minRamMb = 6144
    )
    private val phone = ImageDeviceSnapshot(7200, 2550, 1500 * mib, true, false, 0)

    @Test fun matchesInstalledAndDownloadDecisionsToDifferentDiskRequirements() {
        assertEquals(ImageModelFit.READY, ImageModelFitPolicy.evaluate(model, phone))
        val nearlyFull = phone.copy(freeStorageBytes = 300 * mib)
        assertEquals(ImageModelFit.INSUFFICIENT_STORAGE, ImageModelFitPolicy.evaluate(model, nearlyFull))
        assertEquals(ImageModelFit.READY, ImageModelFitPolicy.evaluate(model, nearlyFull, installed = true))
    }


    @Test fun installedModelRequiresFullWorkspaceButNeverAnotherCheckpoint() {
        val boundary = phone.copy(freeStorageBytes = 32 * mib)
        assertEquals(ImageModelFit.READY, ImageModelFitPolicy.evaluate(model, boundary, installed = true))
        assertEquals(ImageModelFit.INSUFFICIENT_STORAGE, ImageModelFitPolicy.evaluate(
            model, boundary.copy(freeStorageBytes = boundary.freeStorageBytes - 1), installed = true,
        ))
        assertEquals(ImageModelFit.INSUFFICIENT_STORAGE, ImageModelFitPolicy.evaluate(model, boundary))
    }

    @Test fun pausedDownloadUsesTheRemainingBytesPlusItsReserve() {
        val almostFull = phone.copy(freeStorageBytes = 650 * mib)
        assertEquals(ImageModelFit.INSUFFICIENT_STORAGE, ImageModelFitPolicy.evaluate(model, almostFull))
        assertEquals(ImageModelFit.READY, ImageModelFitPolicy.evaluate(
            model, almostFull, remainingTransferBytesWithReserve = 600 * mib
        ))
        assertEquals(ImageModelFit.INSUFFICIENT_STORAGE, ImageModelFitPolicy.evaluate(
            model, almostFull, remainingTransferBytesWithReserve = 651 * mib
        ))
    }

    @Test fun ramAndRuntimeMakeUnsupportedPhonesIneligibleForInstall() {
        val unavailable = ImageModelFitPolicy.evaluate(model, phone.copy(nativeAvailable = false))
        assertEquals(ImageModelFit.BACKEND_UNAVAILABLE, unavailable)
        assertFalse(unavailable.allowsTransfer)
        val ram = ImageModelFitPolicy.evaluate(model, phone.copy(totalRamMb = 5000))
        assertEquals(ImageModelFit.INSUFFICIENT_RAM, ram)
        assertFalse(ram.allowsTransfer)
    }

    @Test fun lowTotalRamStillAllowsDownloadingSoTheLoadCanRefuseLater() {
        val smallPhone = phone.copy(totalRamMb = 4000)
        assertEquals(ImageModelFit.INSUFFICIENT_RAM, ImageModelFitPolicy.evaluate(model, smallPhone))
        val download = ImageModelFitPolicy.downloadFit(model, smallPhone)
        assertTrue(download.allowsTransfer)
        assertFalse(download.canGenerate)
        assertEquals(ImageModelFit.INSUFFICIENT_STORAGE,
            ImageModelFitPolicy.downloadFit(model, smallPhone.copy(freeStorageBytes = 300 * mib)))
        assertEquals(ImageModelFit.BACKEND_UNAVAILABLE,
            ImageModelFitPolicy.downloadFit(model, smallPhone.copy(nativeAvailable = false)))
    }

    @Test fun temporaryPressureAllowsTransferButNotGeneration() {
        for ((state, expected) in listOf(
            phone.copy(availableRamMb = 1200) to ImageModelFit.LOW_HEADROOM,
            phone.copy(lowMemory = true) to ImageModelFit.LOW_HEADROOM,
            phone.copy(thermalStatus = 3) to ImageModelFit.TOO_HOT,
            phone.copy(memoryReserveBytes = 1450 * mib) to ImageModelFit.LOW_HEADROOM,
        )) {
            val fit = ImageModelFitPolicy.evaluate(model, state)
            assertEquals(expected, fit)
            assertTrue(fit.allowsTransfer)
            assertFalse(fit.canGenerate)
        }
    }
}
