package com.ai.tinymodels.feature.discover

import org.junit.Assert.assertEquals
import org.junit.Test

class ArticleReaderMathTest {
    @Test
    fun `progress follows the last visible block`() {
        assertEquals(0f, articleProgress(firstVisible = 0, lastVisible = 0, total = 0))
        assertEquals(.25f, articleProgress(firstVisible = 0, lastVisible = 0, total = 4))
        assertEquals(1f, articleProgress(firstVisible = 2, lastVisible = 3, total = 4))
    }

    @Test
    fun `text size steps stay inside readable bounds`() {
        assertEquals(1.15f, articleTextScale(1f, steps = 1), .001f)
        assertEquals(1.45f, articleTextScale(1.45f, steps = 1), .001f)
        assertEquals(.85f, articleTextScale(1f, steps = -3), .001f)
    }
}
