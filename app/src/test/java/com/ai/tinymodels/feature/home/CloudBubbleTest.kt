package com.ai.tinymodels.feature.home

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class CloudBubbleTest {
    // One short word, one line, two lines, and long translations with large text.
    private val sizes = listOf(90f to 52f, 210f to 52f, 210f to 76f, 210f to 172f, 560f to 52f, 330f to 260f)

    @Test
    fun `no puff is cut off at the edge`() = eachSize { width, height, puffs ->
        for (puff in puffs) assertTrue("$width x $height $puff", puff.x - puff.r >= -.01f && puff.x + puff.r <= width + .01f && puff.y - puff.r >= -.01f && puff.y + puff.r <= height + .01f)
    }

    @Test
    fun `the whole text lies on the cloud`() = eachSize { width, height, puffs ->
        val inset = cloudInset(height, PUFF)
        fun covered(x: Float, y: Float) = x in inset..width - inset && y in inset..height - inset || puffs.any { hypot(x - it.x, y - it.y) <= it.r }
        for (step in 0..100) {
            val x = CLOUD_TEXT_X + (width - 2 * CLOUD_TEXT_X) * step / 100
            val y = CLOUD_TEXT_Y + (height - 2 * CLOUD_TEXT_Y) * step / 100
            for ((px, py) in listOf(x to CLOUD_TEXT_Y, x to height - CLOUD_TEXT_Y, CLOUD_TEXT_X to y, width - CLOUD_TEXT_X to y)) assertTrue("$width x $height at $px, $py", covered(px, py))
        }
    }

    @Test
    fun `a longer text gets more puffs, not stretched ones`() {
        assertTrue(cloudPuffs(560f, 52f, PUFF).size > cloudPuffs(210f, 52f, PUFF).size)
        assertTrue(cloudPuffs(210f, 172f, PUFF).size > cloudPuffs(210f, 76f, PUFF).size)
    }

    private fun eachSize(check: (Float, Float, List<Puff>) -> Unit) = sizes.forEach { (width, height) -> check(width, height, cloudPuffs(width, height, PUFF)) }

    private companion object { const val PUFF = CLOUD_PUFF }
}
