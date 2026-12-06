package com.ai.tinymodels.feature.home

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageSegmentsTest {

    @Test
    fun `tiny models do not steal width from the free storage segment`() {
        val segments = StorageSegmentsPolicy.of(modelBytes = 10_000, freeBytes = 10_000, totalBytes = 20_000)

        assertEquals(0.5f, segments.freeFraction, 0.0001f)
    }

    @Test
    fun `other files are included in the capacity bar`() {
        val segments = StorageSegmentsPolicy.of(modelBytes = 200, freeBytes = 300, totalBytes = 1_000)

        assertEquals(0.2f, segments.modelsFraction, 0.001f)
        assertEquals(0.5f, segments.otherFraction, 0.001f)
        assertEquals(0.3f, segments.freeFraction, 0.001f)
        assertEquals(500L, segments.otherBytes)
    }

    @Test
    fun `inconsistent snapshots cannot create a negative other segment`() {
        val segments = StorageSegmentsPolicy.of(modelBytes = 200, freeBytes = 300, totalBytes = 400)

        assertEquals(0L, segments.otherBytes)
        assertEquals(0.4f, segments.modelsFraction, 0.001f)
        assertEquals(0.6f, segments.freeFraction, 0.001f)
    }

    @Test
    fun `zero readings produce no measured segments`() {
        assertEquals(StorageSegments(0f, 0f, 0f, 0L), StorageSegmentsPolicy.of(0, 0, 0))
    }
}
