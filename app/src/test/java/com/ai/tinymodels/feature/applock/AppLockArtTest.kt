package com.ai.tinymodels.feature.applock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockArtTest {
    @Test fun ribbonCrestSitsAboveBadgeAndLeavesRoomForWordmark() {
        for (step in 0..24) {
            val ribbon = ribbonFrame(step / 24f, bottom = false)
            assertTrue(ribbon.crestX in .47f.. .68f)
            assertTrue(ribbon.crestY in .16f.. .38f)
            assertTrue(ribbon.leftY > ribbon.crestY + .30f)
            assertTrue(ribbon.rightY > ribbon.crestY + .12f)
        }
    }

    @Test fun motionHasTravelAndLoopsWithoutSnapping() {
        for (bottom in listOf(false, true)) {
            val start = ribbonFrame(0f, bottom)
            val middle = ribbonFrame(.5f, bottom)
            assertTrue(kotlin.math.abs(start.crestX - middle.crestX) > .035f)
            assertEquals(start, ribbonFrame(1f, bottom))
        }
    }

    @Test fun ribbonHalosFadeBeforeTheDrawingBounds() {
        for (center in listOf(.51f, .55f, .62f)) {
            val radius = ribbonGlowRadius(center)
            assertTrue(center - radius > 0f)
            assertTrue(center + radius < 1f)
        }
    }

    @Test fun lowerRibbonHasItsOwnSilhouette() {
        assertTrue(ribbonFrame(0f, bottom = true).crestX < .45f)
        assertTrue(ribbonFrame(0f, bottom = false).crestX > .5f)
    }

    @Test fun countdownArcUsesRemainingFractionWithoutOverdrawing() {
        assertEquals(360f, countdownSweep(1.1f), 0f)
        assertEquals(90f, countdownSweep(.25f), 0f)
        assertEquals(0f, countdownSweep(-.1f), 0f)
        assertEquals(0f, countdownSweep(Float.NaN), 0f)
    }
}
