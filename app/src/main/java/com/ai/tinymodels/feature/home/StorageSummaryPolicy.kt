package com.ai.tinymodels.feature.home

/** Storage headline for the dashboard: whether free space is tight. */
data class StorageSummary(val lowSpace: Boolean)

object StorageSummaryPolicy {

    fun evaluate(freeBytes: Long, largestModelBytes: Long): StorageSummary {
        if (largestModelBytes <= 0L) return StorageSummary(lowSpace = false)
        val required = (largestModelBytes * 1.1).toLong()
        return StorageSummary(lowSpace = freeBytes < required)
    }
}
