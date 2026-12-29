package com.ai.tinymodels.feature.games

import com.ai.tinymodels.core.ui.tiny.TinyMood
import com.ai.tinymodels.domain.games.ConnectFourBoard
import com.ai.tinymodels.domain.games.PaperQuizGame
import com.ai.tinymodels.domain.games.QuizKind
import com.ai.tinymodels.domain.games.QuizQuestion
import com.ai.tinymodels.domain.games.RiddleGame
import com.ai.tinymodels.domain.games.TwentyAnswer
import com.ai.tinymodels.domain.games.TwentyQuestions
import com.ai.tinymodels.domain.games.WordGame
import com.ai.tinymodels.domain.games.XoBoard
import com.ai.tinymodels.domain.games.XoMark
import com.ai.tinymodels.domain.games.chess.ChessGame
import com.ai.tinymodels.feature.daily.ChallengeMessage
import com.ai.tinymodels.feature.daily.puzzleScene
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTinyTest {
    private fun chess(moves: String, work: GameWork? = null, hint: Boolean = false) = chessScene(ChessGame.restore(true, moves), work, hint)

    @Test fun `in chess Tiny acts out what happens to the model's side`() {
        assertEquals(TinyMood.THINKING, chess("e2e4", GameWork.THINKING).rest)
        assertEquals(TinyMood.CURIOUS, chess("e2e4 e7e5").rest)
        assertEquals("you took something", TinyMood.SURPRISED, chess("e2e4 d7d5 e4d5", GameWork.SAVING).moment)
        assertEquals("it took something", TinyMood.HAPPY, chess("e2e4 d7d5 e4d5 d8d5").moment)
        assertEquals("you gave check", TinyMood.SURPRISED, chess("e2e4 f7f6 d1h5", GameWork.THINKING).moment)
        assertEquals("a queen down", TinyMood.WORRIED, chess("e2e4 e7e5 d1g4 d8h4 g4h4 a7a6").rest)
        assertEquals(TinyMood.POINTING, chess("e2e4 e7e5", hint = true).rest)
        assertEquals("you won: Tiny is happy for you", TinyMood.CHEER, chess("e2e4 e7e5 f1c4 b8c6 d1h5 g8f6 h5f7").rest)
        assertEquals("a kind winner", TinyMood.LOVE, chess("f2f3 e7e5 g2g4 d8h4").rest)
    }

    @Test fun `each move is a new moment and only your turn makes Tiny sleepy`() {
        assertNotEquals(chess("e2e4").key, chess("e2e4 e7e5").key)
        assertTrue(chess("e2e4 e7e5").waiting)
        assertFalse(chess("e2e4", GameWork.THINKING).waiting)
        assertFalse(chess("f2f3 e7e5 g2g4 d8h4").waiting)
    }

    @Test fun `a move from winning worries Tiny on the small boards`() {
        assertEquals(TinyMood.WORRIED, xoScene(XoBoard.restore(XoMark.X, "0418"), false, false).rest)
        assertEquals(TinyMood.CURIOUS, xoScene(XoBoard.restore(XoMark.X, "04"), false, false).rest)
        assertEquals(TinyMood.CHEER, xoScene(XoBoard.restore(XoMark.X, "04182"), false, false).rest)
        assertEquals(TinyMood.WORRIED, connectFourScene(ConnectFourBoard.restore(true, "001122"), false, false).rest)
        assertEquals(TinyMood.POINTING, connectFourScene(ConnectFourBoard.restore(true, "001122"), false, hint = true).rest)
        assertEquals(TinyMood.THINKING, connectFourScene(ConnectFourBoard.restore(true, "0"), thinking = true, hint = false).rest)
    }

    @Test fun `word guesses get a reaction`() {
        val game = WordGame.start("crane")
        assertEquals(TinyMood.HAPPY, wordScene(game.guess("crate")!!, false).moment)
        assertEquals("not one letter", TinyMood.CONFUSED, wordScene(game.guess("moist")!!, false).moment)
        assertEquals(TinyMood.POINTING, wordScene(game.withHint(game.nextLetterHint()!!), false).moment)
        val last = listOf("moist", "bully", "dizzy", "foggy", "hippo").fold(game) { now, word -> now.guess(word)!! }
        assertEquals("one try left", TinyMood.WORRIED, wordScene(last, false).rest)
        assertEquals(TinyMood.CHEER, wordScene(game.guess("crane")!!, false).rest)
    }

    @Test fun `riddles are read out, and answers are met`() {
        val start = RiddleGame.start(listOf(0, 1, 2, 3, 4))
        assertEquals(TinyMood.THINKING, riddleScene(start, false).rest)
        val asked = start.withText("What has keys but opens no locks?")
        assertEquals(TinyMood.TALKING, riddleScene(asked, false).moment)
        assertEquals(TinyMood.CONFUSED, riddleScene(asked.guess("door", false)!!, false).moment)
        assertEquals(TinyMood.WORRIED, riddleScene(asked.guess("a", false)!!.guess("b", false)!!, false).rest)
        assertEquals(TinyMood.CHEER, riddleScene(asked.guess("piano", true)!!, false).moment)
    }

    @Test fun `twenty questions nods, shakes its head and gets nervous`() {
        val game = TwentyQuestions.start(1)
        assertEquals(TinyMood.LISTENING, twentyScene(game, false).rest)
        assertEquals(TinyMood.HAPPY, twentyScene(game.ask("Is it big?", TwentyAnswer.YES)!!, false).moment)
        assertEquals(TinyMood.CONFUSED, twentyScene(game.ask("Is it big?", TwentyAnswer.NO)!!, false).moment)
        val late = (1..15).fold(game) { now, _ -> now.ask("Is it red?", TwentyAnswer.NO)!! }
        assertEquals(TinyMood.WORRIED, twentyScene(late, false).rest)
    }

    @Test fun `three right answers in a row are celebrated in the quiz`() {
        var game = PaperQuizGame(List(5) { QuizQuestion(QuizKind.SUMMARY, "$it", listOf("a", "b", "c", "d"), 0, "p") })
        assertEquals(TinyMood.CURIOUS, quizScene(game).rest)
        assertEquals(TinyMood.POINTING, quizScene(game.withHint(Random(1))).rest)
        assertEquals(TinyMood.CONFUSED, quizScene(game.answer(2)!!).moment)
        repeat(2) { game = game.answer(0)!!.next() }
        assertEquals(TinyMood.CHEER, quizScene(game.answer(0)!!).moment)
    }

    @Test fun `in the daily puzzles Tiny is on your side`() {
        fun scene(message: ChallengeMessage?, misses: Int = 0) = puzzleScene(false, message, hint = false, misses = misses, busy = false)
        assertEquals(TinyMood.HAPPY, scene(ChallengeMessage.GOOD_MOVE).moment)
        assertEquals(TinyMood.CONFUSED, scene(ChallengeMessage.TRY_AGAIN, 1).moment)
        assertEquals(TinyMood.WORRIED, scene(null, 3).rest)
        assertEquals(TinyMood.CHEER, puzzleScene(true, null, false, 0, false).rest)
    }
}
