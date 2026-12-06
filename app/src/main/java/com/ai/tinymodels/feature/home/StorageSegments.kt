package com.ai.tinymodels.feature.home

/** Actual shares of the storage volume that holds the model files. */
data class StorageSegments(
    val modelsFraction: Float,
    val otherFraction: Float,
    val freeFraction: Float,
    val otherBytes: Long
)

object StorageSegmentsPolicy {

    fun of(modelBytes: Long, freeBytes: Long, totalBytes: Long): StorageSegments {
        val models = modelBytes.coerceAtLeast(0L)
        val free = freeBytes.coerceAtLeast(0L)
        val other = ((totalBytes - free).coerceAtLeast(0L) - models).coerceAtLeast(0L)
        val measuredTotal = models.toDouble() + other + free
        if (measuredTotal == 0.0) return StorageSegments(0f, 0f, 0f, 0L)

        return StorageSegments(
            modelsFraction = (models / measuredTotal).toFloat(),
            otherFraction = (other / measuredTotal).toFloat(),
            freeFraction = (free / measuredTotal).toFloat(),
            otherBytes = other
        )
    }
}
