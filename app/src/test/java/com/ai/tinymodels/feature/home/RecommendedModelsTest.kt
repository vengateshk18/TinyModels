package com.ai.tinymodels.feature.home

import com.ai.tinymodels.domain.model.ModelFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Pure-logic tests for [RecommendedModels.pickForDevice]: RAM tiers and the
 * storage guard that drops a tier when the model would not fit.
 */
class RecommendedModelsTest {

    private val huge = Long.MAX_VALUE / 2

    @Test
    fun `high ram picks high tier`() {
        assertEquals(RecommendedModels.HIGH, RecommendedModels.pickForDevice(12_000, huge))
        assertEquals(RecommendedModels.HIGH, RecommendedModels.pickForDevice(6_000, huge))
    }

    @Test
    fun `medium ram picks medium tier`() {
        assertEquals(RecommendedModels.MEDIUM, RecommendedModels.pickForDevice(5_999, huge))
    }

    @Test
    fun `memory tier does not recommend a model that cannot fit currently`() {
        // MEDIUM needs ~1.83 GB of weights * 1.25 safety + 400 MB floor;
        // 2.5 GB available is not enough. SMALL must be chosen instead.
        assertEquals(RecommendedModels.SMALL, RecommendedModels.pickForDevice(2_500, huge))
    }

    @Test
    fun `low ram picks small tier`() {
        assertEquals(RecommendedModels.SMALL, RecommendedModels.pickForDevice(2_499, huge))
    }

    @Test
    fun `storage guard drops one tier when model does not fit`() {
        val justUnder = (RecommendedModels.MEDIUM.sizeBytes * 1.1).toLong() - 1
        assertEquals(
            RecommendedModels.SMALL,
            RecommendedModels.pickForDevice(8_000, justUnder)
        )
    }

    @Test
    fun `storage guard keeps tier when comfortably fitting`() {
        val fits = (RecommendedModels.MEDIUM.sizeBytes * 1.1).toLong() + 1_000_000L
        assertEquals(
            RecommendedModels.MEDIUM,
            RecommendedModels.pickForDevice(8_000, fits)
        )
    }

    @Test
    fun `no curated model fits returns null`() {
        assertNull(RecommendedModels.pickForDevice(0, 0))
        assertNull(RecommendedModels.pickForDevice(0, huge))
    }

    @Test
    fun `high tier can recommend GGUF as well as LiteRT-LM`() {
        assertEquals(ModelFormat.GGUF, ModelFormat.fromFileName(RecommendedModels.HIGH.fileName))
        assertEquals("Qwen3.5-4B-Q4_K_M.gguf", RecommendedModels.HIGH.fileName)
    }

    @Test
    fun `tiers are ordered small to high`() {
        assertEquals(
            listOf(RecommendedModels.SMALL, RecommendedModels.MEDIUM, RecommendedModels.HIGH),
            RecommendedModels.all
        )
    }
}
