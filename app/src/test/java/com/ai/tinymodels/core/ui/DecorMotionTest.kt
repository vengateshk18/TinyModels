package com.ai.tinymodels.core.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DecorMotionTest {
    @Test
    fun `a loop runs from start to end and again`() {
        assertEquals(listOf(0f, .5f, 0f, .5f), listOf(0L, 500L, 1_000L, 1_500L).map { decorFraction(it, 1_000, reverse = false) })
    }

    @Test
    fun `a swinging loop goes there and back without a jump`() {
        assertEquals(listOf(0f, .5f, 1f, .5f, 0f), listOf(0L, 500L, 1_000L, 1_500L, 2_000L).map { decorFraction(it, 1_000, reverse = true) })
    }

    @Test
    fun `all loops wake up at the same moments so the screen is drawn once for all of them`() {
        // Whenever a loop starts to wait, it ends at the next shared beat.
        for (now in 5_000L..5_200L) {
            val wake = now + decorWait(now)
            assertEquals(0L, wake % DECOR_BEAT_MS)
            assertTrue(wake > now && wake - now <= DECOR_BEAT_MS)
        }
    }

    @Test
    fun `screens that stay open do not ask for a new picture on every frame`() {
        for (file in listOf(
            "feature/models/screens/ModelsTabScreen.kt", "feature/imagegen/ImageStudioEntryCard.kt", "feature/daily/DailyChallengeCard.kt",
            "feature/home/StreakFlame.kt", "feature/chat/ChatTabScreen.kt", "feature/games/GameCatalog.kt", "feature/chat/components/AnimatedVoiceModeWaveform.kt"
        )) assertFalse(file, "rememberInfiniteTransition(" in File("src/main/java/com/ai/tinymodels/$file").readText())
    }
}
