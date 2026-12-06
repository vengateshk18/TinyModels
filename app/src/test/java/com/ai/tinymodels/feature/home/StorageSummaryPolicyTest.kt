package com.ai.tinymodels.feature.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageSummaryPolicyTest {

    @Test
    fun `no warning when free space covers the largest model with headroom`() {
        val largest = 1_000_000L
        val summary = StorageSummaryPolicy.evaluate(
            freeBytes = (largest * 1.1).toLong(),
            largestModelBytes = largest
        )
        assertFalse(summary.lowSpace)
    }

    @Test
    fun `warns when free space is below the largest model plus headroom`() {
        val largest = 1_000_000L
        val summary = StorageSummaryPolicy.evaluate(
            freeBytes = (largest * 1.1).toLong() - 1,
            largestModelBytes = largest
        )
        assertTrue(summary.lowSpace)
    }

    @Test
    fun `no warning when no models are downloaded`() {
        assertFalse(StorageSummaryPolicy.evaluate(freeBytes = 0, largestModelBytes = 0).lowSpace)
    }
}
