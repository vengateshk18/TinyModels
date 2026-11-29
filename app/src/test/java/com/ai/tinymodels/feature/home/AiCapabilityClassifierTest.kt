package com.ai.tinymodels.feature.home

import com.ai.tinymodels.R
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Device capability classification from total RAM. Shared by the Home
 * dashboard and the Device Information screen. Model size is not inferred
 * here — it comes from [RecommendedModels.pickForDevice].
 */
class AiCapabilityClassifierTest {

    private fun label(mb: Long) = AiCapabilityClassifier.classify(mb).labelRes

    @Test fun `low ram phones report the Low tier`() {
        assertEquals(R.string.device_capability_low, label(2_000))
        assertEquals(R.string.device_capability_low, label(1_000))
        assertEquals(AiCapability.LOW, AiCapabilityClassifier.classify(2_000))
    }

    @Test fun `4 GB phones report Limited`() {
        assertEquals(R.string.device_capability_limited, label(4_000))
        assertEquals(R.string.device_capability_limited, label(4_500))
        assertEquals(AiCapability.LIMITED, AiCapabilityClassifier.classify(4_000))
    }

    @Test fun `just under the boundary still reports Low not Unknown`() {
        // A "4 GB" phone usually reports ~3.9 GB totalMem after kernel
        // reservations — it must NEVER read as Unknown.
        assertEquals(R.string.device_capability_low, label(3_900))
        assertEquals(AiCapability.LOW, AiCapabilityClassifier.classify(3_900))
    }

    @Test fun `8 GB phones report Good`() {
        assertEquals(R.string.device_capability_good, label(8_000))
        assertEquals(AiCapability.GOOD, AiCapabilityClassifier.classify(8_000))
    }

    @Test fun `12 GB plus phones report Excellent`() {
        assertEquals(R.string.device_capability_excellent, label(12_500))
        assertEquals(AiCapability.EXCELLENT, AiCapabilityClassifier.classify(12_500))
    }

    @Test fun `unusable readings are the only Unknown case`() {
        assertEquals(R.string.device_capability_unknown, label(0))
        assertEquals(R.string.device_capability_unknown, label(-100))
        assertEquals(AiCapability.UNKNOWN, AiCapabilityClassifier.classify(0))
    }

    @Test fun `classify does not hardcode recommended model size`() {
        // Capability tier is separate from model recommendation, which needs
        // available RAM, storage, quantization, and runtime support.
        assertEquals(AiCapability.LIMITED, AiCapabilityClassifier.classify(4_000))
        assertEquals(AiCapability.GOOD, AiCapabilityClassifier.classify(8_000))
    }
}
