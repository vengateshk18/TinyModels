package com.ai.tinymodels.feature.home

/**
 * Single source of truth for mapping total device RAM to an [AiCapability]
 * tier. Model size is NOT inferred here: actual recommendation needs current
 * available RAM, free storage, model file size, quantization, context, and
 * runtime support (see [RecommendedModels.pickForDevice]).
 *
 * Both the Home dashboard ([HomeViewModel]) and the Device Information screen
 * ([DeviceViewModel]) use this shared classifier, and low-RAM devices still get
 * a meaningful verdict.
 */
object AiCapabilityClassifier {

    /**
     * Returns the capability tier for total device RAM in MB.
     * [AiCapability.UNKNOWN] is reserved for non-positive RAM readings.
     */
    fun classify(totalRamMb: Long): AiCapability = when {
        totalRamMb >= 12_000 -> AiCapability.EXCELLENT
        totalRamMb >= 8_000 -> AiCapability.GOOD
        totalRamMb >= 4_000 -> AiCapability.LIMITED
        totalRamMb > 0 -> AiCapability.LOW
        else -> AiCapability.UNKNOWN
    }
}
