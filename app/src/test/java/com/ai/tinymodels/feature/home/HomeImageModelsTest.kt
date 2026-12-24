package com.ai.tinymodels.feature.home

import com.ai.tinymodels.core.imagegen.ImageModelCatalog
import com.ai.tinymodels.data.imagegen.ImageModelDownloadPhase
import com.ai.tinymodels.data.imagegen.ImageModelDownloadStatus
import com.ai.tinymodels.domain.usecase.model.DownloadStatus
import com.ai.tinymodels.feature.imagegen.ImageDeviceSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeImageModelsTest {
    private val gib = 1024L * 1024 * 1024
    private fun phone(ramMb: Int, free: Long = 64 * gib) = ImageDeviceSnapshot(ramMb, ramMb / 2, free, true, false, 0)

    @Test
    fun `an 8 GB phone is offered the best model it can run without a long wait`() {
        val picks = homeImageModels(phone(7600), emptySet())
        assertEquals(ImageModelCatalog.DREAMSHAPER_LCM_ID, picks.recommended?.manifest?.id)
        assertEquals(ImageModelCatalog.entries.size, picks.options.size)
    }

    @Test
    fun `a 6 GB phone is offered a smaller one and the big ones say what is missing`() {
        val picks = homeImageModels(phone(5600), emptySet())
        assertEquals(ImageModelCatalog.TINY_SD_ID, picks.recommended?.manifest?.id)
        val big = picks.options.first { it.manifest.id == ImageModelCatalog.SD15_ID }
        assertEquals(ModelFit.NEEDS_RAM, big.fit)
    }

    @Test
    fun `levels go from low to high`() {
        val picks = homeImageModels(phone(12_000), emptySet())
        assertEquals(picks.options.map { it.tier }.sorted(), picks.options.map { it.tier })
        assertEquals(HomeTier.LOW, picks.options.first { it.manifest.id == ImageModelCatalog.SDXS_ID }.tier)
        assertEquals(HomeTier.MEDIUM, picks.options.first { it.manifest.id == ImageModelCatalog.DREAMSHAPER_LCM_ID }.tier)
        assertEquals(HomeTier.HIGH, picks.options.first { it.manifest.id == ImageModelCatalog.SD15_ID }.tier)
    }

    @Test
    fun `without storage or on a phone that cannot draw nothing is recommended`() {
        val full = homeImageModels(phone(8000, free = 10_000_000), emptySet())
        assertNull(full.recommended)
        assertTrue(full.options.all { it.fit == ModelFit.NEEDS_STORAGE })
        assertNull(homeImageModels(phone(8000).copy(nativeAvailable = false), emptySet()).recommended)
    }

    @Test
    fun `when only the best one lacks storage the next that fits is recommended`() {
        val picks = homeImageModels(phone(7600, free = 1_600_000_000), emptySet())
        assertEquals(ImageModelCatalog.TINY_SD_ID, picks.recommended?.manifest?.id)
    }

    @Test
    fun `a model that is already here needs no storage`() {
        val picks = homeImageModels(phone(7600, free = 1_000_000_000), setOf(ImageModelCatalog.SD15_ID))
        val own = picks.options.first { it.manifest.id == ImageModelCatalog.SD15_ID }
        assertTrue(own.installed)
        assertEquals(ModelFit.FITS, own.fit)
        assertFalse(picks.options.first { it.manifest.id == ImageModelCatalog.SDXS_ID }.installed)
    }

    @Test
    fun `text models have the same three levels`() {
        assertEquals(HomeTier.LOW, RecommendedModels.LIQUID_230M.tier)
        assertEquals(HomeTier.MEDIUM, RecommendedModels.GEMMA_E2B.tier)
        assertEquals(HomeTier.HIGH, RecommendedModels.GEMMA_E4B.tier)
    }

    @Test
    fun `an image download looks like every other download on Home`() {
        fun state(phase: ImageModelDownloadPhase, installed: Boolean = false) =
            ImageModelDownloadStatus(phase, 50, 200, 0, bytesPerSecond = 7).asDownloadState(installed)
        assertEquals(DownloadStatus.IDLE, state(ImageModelDownloadPhase.IDLE).status)
        assertEquals(DownloadStatus.WAITING_FOR_NETWORK, state(ImageModelDownloadPhase.QUEUED).status)
        val running = state(ImageModelDownloadPhase.DOWNLOADING)
        assertEquals(DownloadStatus.DOWNLOADING, running.status)
        assertEquals(.25f, running.progress, .001f)
        assertEquals(7L, running.bytesPerSecond)
        assertEquals(DownloadStatus.CHECKING_SIZE, state(ImageModelDownloadPhase.VERIFYING).status)
        assertEquals(DownloadStatus.PAUSED, state(ImageModelDownloadPhase.PAUSED).status)
        assertEquals(DownloadStatus.FAILED, state(ImageModelDownloadPhase.FAILED).status)
        assertEquals(DownloadStatus.COMPLETED, state(ImageModelDownloadPhase.IDLE, installed = true).status)
    }
}
