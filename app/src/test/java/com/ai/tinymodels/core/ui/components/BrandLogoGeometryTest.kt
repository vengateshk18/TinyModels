package com.ai.tinymodels.core.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorMatrix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Geometry contract for [TinyModelsLogo]. The launcher artwork fills only part
 * of its adaptive-icon canvas, so the composable upscales it — but never to the
 * point where the logo touches the box edge: a tile pressed against the edge
 * looks clipped and harsh.
 */
class BrandLogoGeometryTest {

    @Test
    fun `themed artwork maps light and dark logo details to the active palette`() {
        val plate = Color(0xFF282436)
        val ink = Color(0xFFEADDFF)
        val tint = themeLogoColorMatrix(ink = ink, plate = plate)

        assertPixel(plate, tint, floatArrayOf(255f, 255f, 255f, 255f))
        assertPixel(ink, tint, floatArrayOf(0f, 0f, 0f, 255f))
        assertEquals(80f, tint.channel(3, floatArrayOf(60f, 100f, 150f, 80f)), 0.001f)
    }

    private fun assertPixel(expected: Color, tint: ColorMatrix, source: FloatArray) {
        assertEquals(expected.red * 255f, tint.channel(0, source), 0.001f)
        assertEquals(expected.green * 255f, tint.channel(1, source), 0.001f)
        assertEquals(expected.blue * 255f, tint.channel(2, source), 0.001f)
    }

    private fun ColorMatrix.channel(row: Int, source: FloatArray): Float =
        source.indices.fold(this[row, 4]) { value, column -> value + this[row, column] * source[column] }

    @Test
    fun `the artwork is upscaled so it fills most of the box`() {
        assertEquals(
            LOGO_VISIBLE_FRACTION,
            LOGO_CANVAS_ART_FRACTION * logoUpscale(),
            0.0001f
        )
    }

    @Test
    fun `there is real padding on every side`() {
        // At least 5% of the box per side, so the rounded tile edge is clearly
        // inside the bounds instead of being clipped by them.
        assertTrue("visible fraction is too large", LOGO_VISIBLE_FRACTION <= 0.90f)
        assertTrue("logo would be too small", LOGO_VISIBLE_FRACTION >= 0.78f)
    }

    @Test
    fun `the upscale never lets the artwork exceed the box`() {
        assertTrue(LOGO_CANVAS_ART_FRACTION * logoUpscale() <= 1f)
    }

    @Test
    fun `the logo is presented as a rounded card, never a sharp square`() {
        // A card corner has to be clearly visible, not a token 2–3%.
        assertTrue("corner radius is too subtle", LOGO_CORNER_FRACTION >= 0.20f)
        // …but not so round that it turns into a circle / pill.
        assertTrue("corner radius is too round", LOGO_CORNER_FRACTION <= 0.28f)
    }
}
