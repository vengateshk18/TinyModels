package com.ai.tinymodels.feature.tiny

import com.ai.tinymodels.core.ui.feed.FeedAnimation
import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.domain.games.GameOutcome
import com.ai.tinymodels.domain.games.XoResult
import com.ai.tinymodels.feature.chat.model.BubbleStatus
import com.ai.tinymodels.feature.chat.voice.VoiceVisualState
import com.ai.tinymodels.feature.imagegen.StudioPhase
import com.ai.tinymodels.feature.onboarding.OnboardingArt
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TinyMoodsTest {
    @Test
    fun `in a chat Tiny shows what the model is doing`() {
        assertEquals(TinyMood.LISTENING, BubbleStatus.PREPARING.tinyMood)
        assertEquals(TinyMood.THINKING, BubbleStatus.THINKING.tinyMood)
        assertEquals(TinyMood.CURIOUS, BubbleStatus.BROWSING.tinyMood)
        assertEquals(TinyMood.TALKING, BubbleStatus.RESPONDING.tinyMood)
        assertEquals(TinyMood.CONFUSED, BubbleStatus.NO_ANSWER.tinyMood)
        // Finished replies keep their plain icon: a list full of moving faces would be noise.
        assertNull(BubbleStatus.DETAILS.tinyMood)
        assertNull(BubbleStatus.INTERRUPTED.tinyMood)
    }

    @Test
    fun `in Voice Mode the face shows whose turn it is`() {
        assertEquals(
            listOf(TinyMood.SLEEPY, TinyMood.IDLE, TinyMood.LISTENING, TinyMood.THINKING, TinyMood.TALKING),
            listOf(VoiceVisualState.NOT_READY, VoiceVisualState.IDLE, VoiceVisualState.LISTENING, VoiceVisualState.THINKING, VoiceVisualState.SPEAKING).map { it.tinyMood }
        )
    }

    @Test
    fun `Tiny is glad when you win and a good sport when you lose`() {
        assertEquals(TinyMood.CHEER, GameOutcome.WIN.tinyMood)
        assertEquals(TinyMood.HAPPY, GameOutcome.DRAW.tinyMood)
        assertEquals(TinyMood.CURIOUS, GameOutcome.LOSS.tinyMood)
        assertEquals(TinyMood.CHEER, XoResult.HUMAN_WIN.tinyMood)
        assertEquals(TinyMood.CURIOUS, XoResult.MODEL_WIN.tinyMood)
        assertEquals(TinyMood.HAPPY, XoResult.DRAW.tinyMood)
    }

    @Test
    fun `while a picture is made Tiny paints`() {
        assertEquals(TinyMood.SLEEPY, StudioPhase.LOADING.tinyMood)
        assertEquals(TinyMood.PAINTING, StudioPhase.GENERATING.tinyMood)
        assertEquals(TinyMood.CURIOUS, StudioPhase.CHECKING.tinyMood)
        assertEquals(TinyMood.HAPPY, StudioPhase.SAVING.tinyMood)
    }

    @Test
    fun `empty and error screens look puzzled or curious but never sad`() {
        assertEquals(TinyMood.CURIOUS, FeedAnimation.SEARCHING.mood)
        assertEquals(TinyMood.CONFUSED, FeedAnimation.EMPTY.mood)
        assertEquals("Nothing went wrong, Tiny just rests until the connection is back", TinyMood.SLEEPY, FeedAnimation.OFFLINE.mood)
        val moods = OnboardingArt.entries.map { it.tinyMood }
        assertEquals(OnboardingArt.entries.size, moods.toSet().size)
    }

    @Test
    fun `there is only one robot left`() {
        val sources = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.toList()
        for (old in listOf("ChatStarterAvatar", "LoadingMascot(", "FeedLottie(")) {
            assertFalse(old, sources.any { old in it.readText() })
        }
        for (screen in listOf(
            "feature/chat/components/ChatLaunchpad.kt", "feature/chat/components/ThinkingBlock.kt", "feature/chat/components/ModelLoadingDialog.kt",
            "feature/chat/voice/VoiceAdaptiveBody.kt", "core/ui/components/StateViews.kt", "core/ui/feed/FeedMessage.kt", "feature/games/GameUiKit.kt",
            "feature/games/XoScreen.kt", "feature/daily/DailyChallengeScreen.kt", "feature/imagegen/StudioProgressStage.kt", "feature/onboarding/OnboardingScenes.kt"
        )) assertTrue(screen, "Tiny(" in File("src/main/java/com/ai/tinymodels/$screen").readText())
    }

    @Test
    fun `losing tic-tac-toe brings no trophy`() {
        val header = File("src/main/java/com/ai/tinymodels/feature/games/XoScreen.kt").readText().substringAfter("fun TurnHeader(").substringBefore("fun PlayerTab(")
        assertFalse("EmojiEvents" in header)
    }

    @Test
    fun `the button on a chat error does something`() {
        val room = File("src/main/java/com/ai/tinymodels/feature/chat/ChatRoomScreen.kt").readText()
        assertTrue("SnackbarResult.ActionPerformed" in room)
    }
}
