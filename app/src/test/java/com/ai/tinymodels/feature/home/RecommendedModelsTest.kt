package com.ai.tinymodels.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecommendedModelsTest {

    private val spacious = 16_000_000_000L

    @Test
    fun `a low memory device can start with the 350M model`() {
        val model = RecommendedModels.pickForDevice(AiCapability.LOW, 1_000, spacious)

        assertEquals("LFM2.5-350M_int4.litertlm", model?.fileName)
    }

    @Test
    fun `a phone with less available RAM falls back to the smallest model`() {
        val model = RecommendedModels.pickForDevice(AiCapability.GOOD, 650, spacious)

        assertEquals("LFM2.5-230M_int4.litertlm", model?.fileName)
    }

    @Test
    fun `storage headroom can fall back from Gemma even when RAM is available`() {
        val model = RecommendedModels.pickForDevice(AiCapability.GOOD, 6_000, 2_600_000_000L)

        assertEquals("LFM2.5-1.2B-Instruct_int4_gpu.litertlm", model?.fileName)
    }

    @Test
    fun `high quality model is selectable only on excellent devices with headroom`() {
        fun gemmaE4bFit(capability: AiCapability, availableRam: Long) =
            RecommendedModels.optionsForDevice(capability, availableRam, spacious)
                .single { it.model.fileName == "gemma-4-E4B-it.litertlm" }.fit

        assertEquals(ModelFit.FITS, gemmaE4bFit(AiCapability.EXCELLENT, 6_000))
        assertEquals(ModelFit.NEEDS_EXCELLENT_DEVICE, gemmaE4bFit(AiCapability.GOOD, 6_000))
        assertEquals(ModelFit.NEEDS_RAM, gemmaE4bFit(AiCapability.EXCELLENT, 4_000))
    }

    @Test
    fun `first run shows both blockers when every model exceeds RAM and storage`() {
        val options = RecommendedModels.optionsForDevice(AiCapability.LOW, 500, 100_000_000L)

        assertEquals(ModelFit.NEEDS_RAM_AND_STORAGE, options.first().fit)
        assertNull(RecommendedModels.defaultModel(AiCapability.LOW, options))
    }
}
