package com.ai.tinymodels.feature.chat.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceBodyLayoutTest {
    @Test fun landscapeUsesTwoPanesWithRoomForControls() {
        for ((width, height) in listOf(740 to 244, 520 to 232, 962 to 518)) {
            val layout = VoiceBodyLayout(width, height, 1f)
            assertTrue(layout.split)
            assertTrue(layout.orbDp in 100..height)
            assertTrue(width - layout.orbDp > 220)
        }
        assertTrue(VoiceBodyLayout(740, 244, 1f).compact)
        assertFalse(VoiceBodyLayout(962, 518, 1f).compact)
    }

    @Test fun shortNarrowWindowReservesControlsBeforeSizingOrb() {
        val layout = VoiceBodyLayout(326, 216, 1f)
        assertFalse(layout.split)
        assertTrue(layout.compact)
        assertTrue(layout.orbDp in 0..96)
        assertEquals(0, VoiceBodyLayout(300, 144, 1.4f).orbDp)
    }

    @Test fun largeFontsGetMoreRoomForText() {
        val regular = VoiceBodyLayout(384, 540, 1f)
        val large = VoiceBodyLayout(384, 540, 1.8f)
        assertTrue(large.orbDp < regular.orbDp)
        assertTrue(large.compact)
    }

    @Test fun portraitRemainsStackedAndKeepsOriginalOrbScale() {
        val portrait = VoiceBodyLayout(393, 735, 1f)
        assertFalse(portrait.split)
        assertFalse(portrait.compact)
        assertEquals(250, portrait.orbDp)
        assertFalse(VoiceBodyLayout(840, 960, 1f).split)
        assertFalse(VoiceBodyLayout(368, 318, 1f).split)
    }

    @Test fun constrainedWaveformNeverCalculatesNegativeBarWidths() {
        for (width in listOf(0f, 30f, 52f, 80f, 240f)) {
            val gap = voiceBarGap(width, 20, 3f)
            assertTrue(gap in 0f..3f)
            assertTrue(width - gap * 19 >= 0f)
        }
        assertEquals(3f, voiceBarGap(180f, 20, 3f), 0f)
    }
}
