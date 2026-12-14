package com.ai.tinymodels.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FontSizeDraftTest {
    @Test
    fun `drag previews every step but only the final choice is saved`() {
        val writes = mutableListOf<Float>()
        val start = FontSizeDraft.fromScale(1f)
        val preview = start.preview(95f).preview(110f).preview(119.9f)
        assertEquals(120, preview.percent)
        assertTrue(writes.isEmpty())
        val saved = preview.finish { writes += it }
        saved.finish { writes += it }
        assertEquals(listOf(1.2f), writes)
    }

    @Test
    fun `returning to the starting size or resetting twice does not write twice`() {
        val writes = mutableListOf<Float>()
        val start = FontSizeDraft.fromScale(1.1000001f)
        val restored = start.preview(95f).preview(110f).finish { writes += it }
        assertTrue(writes.isEmpty())
        val reset = restored.reset().finish { writes += it }
        assertEquals(100, reset.percent)
        reset.reset().finish { writes += it }
        assertEquals(listOf(1f), writes)
    }

    @Test
    fun `two immediate increments and a reset build on the last submission`() {
        val writes = mutableListOf<Float>()
        val first = FontSizeDraft.fromScale(1f).larger().finish { writes += it }
        val second = first.larger().finish { writes += it }
        second.reset().finish { writes += it }
        assertEquals(listOf(1.05f, 1.1f, 1f), writes)
    }

    @Test
    fun `buttons and slider share the same ten sizes and clamp at both ends`() {
        val small = FontSizeDraft.fromScale(.50f)
        assertEquals(85, small.smaller().percent)
        val positions = generateSequence(small) { it.larger() }.take(10).toList()
        assertEquals((85..130 step 5).toList(), positions.map { it.percent })
        assertEquals(130, positions.last().larger().percent)
        assertEquals(125, FontSizeDraft.fromScale(2f).smaller().percent)
        assertEquals(100, FontSizeDraft.fromScale(Float.NaN).percent)
    }
}
