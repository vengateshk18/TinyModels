package com.ai.tinymodels.feature.imagegen

import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.data.imagegen.ImageModelDownloadPhase
import com.ai.tinymodels.data.imagegen.ImageModelDownloadStatus
import com.ai.tinymodels.domain.model.DeviceFitLevel
import com.ai.tinymodels.domain.usecase.model.FileRowPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudioModelFilePresentationTest {
    @Test fun `SDXS downloads in the app from its exact pinned file`() {
        val model = requireNotNull(ImageModelCatalog.find(ImageModelCatalog.SDXS_ID))
        val file = model.files.single()
        assertEquals(
            "https://huggingface.co/concedo/sdxs-512-tinySDdistilled-GGUF/resolve/3144d898d61492f8382ffcabec055733fc5b2a0e/sdxs-512-tinySDdistilled_Q8_0.gguf",
            file.downloadUrl,
        )
        assertEquals(file.downloadUrl, studioDirectModelLink(model.id, file))
        assertNull(studioDirectModelLink("unreviewed", file))
    }

    @Test fun `reviewed in-app link shares its own pinned download URL`() {
        val model = requireNotNull(ImageModelCatalog.find(ImageModelCatalog.LCM_ID))
        val file = model.files.single()
        assertEquals(requireNotNull(file.downloadUrl), studioDirectModelLink(model.id, file))
    }

    @Test fun `phase survives adapter and partial bytes use only this file range`() {
        val paused = ImageModelDownloadStatus(ImageModelDownloadPhase.PAUSED, 113L, 190L, 900L)
        val file = studioModelFileState(paused, installed = false, fileBytes = 90L, offset = 100L)
        assertEquals(FileRowPhase.PAUSED, file.row.phase)
        assertEquals(13L, file.row.downloadedBytes)
        assertEquals(90L, file.row.totalBytes)
        assertFalse(file.verifying)
        assertEquals(FileRowPhase.QUEUED, studioModelFileState(paused.copy(phase = ImageModelDownloadPhase.QUEUED), false, 90L).row.phase)
        assertEquals(FileRowPhase.FAILED, studioModelFileState(paused.copy(phase = ImageModelDownloadPhase.FAILED), false, 90L).row.phase)
    }

    @Test fun `only the receiving file gets measured transfer speed`() {
        val transfer = ImageModelDownloadStatus(
            ImageModelDownloadPhase.DOWNLOADING, 110L, 200L, 900L, bytesPerSecond = 45L,
        )
        assertEquals(45L, studioModelFileState(transfer, false, 100L, offset = 100L).row.bytesPerSecond)
        assertEquals(0L, studioModelFileState(transfer, false, 100L).row.bytesPerSecond)
    }

    @Test fun `transfer does not show Open until verified install is observed`() {
        val transfer = ImageModelDownloadStatus(ImageModelDownloadPhase.VERIFYING, 90L, 90L, 900L)
        assertTrue(studioModelFileState(transfer, false, 90L).verifying)
        assertTrue(studioModelFileState(transfer.copy(phase = ImageModelDownloadPhase.COMPLETE), false, 90L).verifying)
        assertEquals(FileRowPhase.DOWNLOADED, studioModelFileState(transfer, true, 90L).row.phase)
    }

    @Test fun `new download requires agreement but accepted terms do not interrupt retry`() {
        assertEquals(StudioDownloadTap.CONFIRM, studioDownloadTap(ImageModelDownloadPhase.IDLE, true, false))
        assertEquals(StudioDownloadTap.START, studioDownloadTap(ImageModelDownloadPhase.FAILED, true, true))
        assertEquals(StudioDownloadTap.START, studioDownloadTap(ImageModelDownloadPhase.PAUSED, true, true))
    }

    @Test fun `no download from a blocked fit or after verification has begun`() {
        assertEquals(StudioDownloadTap.NONE, studioDownloadTap(ImageModelDownloadPhase.IDLE, false, false))
        assertEquals(StudioDownloadTap.NONE, studioDownloadTap(ImageModelDownloadPhase.VERIFYING, true, true))
        assertEquals(StudioDownloadTap.NONE, studioDownloadTap(ImageModelDownloadPhase.COMPLETE, true, true))
    }

    @Test fun `import-only placeholder cannot bypass full required storage`() {
        val importPlaceholder = ImageModelDownloadStatus(ImageModelDownloadPhase.IDLE, 0L, 0L, 0L)
        assertNull(studioTransferBudget(importPlaceholder, managedDownload = false))
        val resumable = ImageModelDownloadStatus(ImageModelDownloadPhase.PAUSED, 500L, 600L, 200L)
        assertEquals(200L, studioTransferBudget(resumable, managedDownload = true))
    }

    @Test fun `device fit remains unknown until measured and separates heat from hard limits`() {
        assertEquals(DeviceFitLevel.UNKNOWN, studioFileFit(null))
        assertEquals(DeviceFitLevel.UNKNOWN, studioFileFit(ImageModelFit.BACKEND_UNAVAILABLE))
        assertEquals(DeviceFitLevel.TOO_LARGE, studioFileFit(ImageModelFit.INSUFFICIENT_RAM))
        assertEquals(DeviceFitLevel.BORDERLINE, studioFileFit(ImageModelFit.TOO_HOT))
        assertEquals(DeviceFitLevel.GOOD, studioFileFit(ImageModelFit.READY))
    }
}
