package com.ai.tinymodels.domain.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordPlayTest {
    private val shadow = Riddle("shadow", listOf("shadows"), "I follow you all day but vanish at night.")

    @Test
    fun `riddle answers accept articles, plurals, aliases and short sentences`() {
        assertTrue(Riddles.matches("A shadow!", shadow))
        assertTrue(Riddles.matches("shadows", shadow))
        assertTrue(Riddles.matches("Is it your shadow?", shadow))
        assertFalse(Riddles.matches("shade", shadow))
        assertFalse(Riddles.matches("", shadow))
    }

    @Test
    fun `model riddles may not contain the answer`() {
        assertEquals("I am dark and follow you.", RiddlePrompt.clean("Riddle: I am dark and follow you.", shadow))
        assertNull(RiddlePrompt.clean("I am your shadow.", shadow))
        assertNull(RiddlePrompt.clean("Hi", shadow))
        assertTrue(RiddlePrompt.write(shadow).contains("\"shadow\""))
    }

    @Test
    fun `a riddle round allows three guesses then moves on`() {
        var game = RiddleGame.start(listOf(0, 1, 2, 3, 4))
        game = game.withText("A riddle")
        game = game.guess("wrong", correct = false)!!.guess("wrong again", correct = false)!!
        assertEquals(RiddleRoundState.PLAYING, game.round.state)
        game = game.guess("still wrong", correct = false)!!
        assertEquals(RiddleRoundState.MISSED, game.round.state)
        assertNull(game.guess("late", correct = true))
        game = game.next()
        assertEquals(1, game.index)
        game = game.withText("Another").guess("right", correct = true)!!
        assertEquals(RiddleRoundState.SOLVED, game.round.state)
        assertEquals(1, game.solved)
    }

    @Test
    fun `riddle sessions end after five rounds and need three solves to win`() {
        var game = RiddleGame.start(listOf(0, 1, 2, 3, 4))
        repeat(5) { round ->
            game = game.withText("R$round").guess("x", correct = round < 3)!!
            if (round < 3) assertEquals(RiddleRoundState.SOLVED, game.round.state)
            else game = game.reveal()
            if (round < 4) game = game.next()
        }
        assertTrue(game.finished)
        assertEquals(GameOutcome.WIN, game.outcome)
        assertEquals(game, RiddleGame.decode(game.encode()))
    }

    @Test
    fun `twenty questions answers are parsed from short replies`() {
        assertEquals(TwentyAnswer.YES, TwentyPrompt.parse("Yes."))
        assertEquals(TwentyAnswer.NO, TwentyPrompt.parse("**No**, it is not."))
        assertEquals(TwentyAnswer.SOMETIMES, TwentyPrompt.parse("Sometimes"))
        assertNull(TwentyPrompt.parse("I cannot say"))
        assertTrue(TwentyPrompt.answer(TwentySecret("penguin", listOf(), TwentyCategory.ANIMAL), "Can it fly?")
            .contains("penguin"))
    }

    @Test
    fun `naming the secret wins and twenty questions without it loses`() {
        val penguin = TwentySecret("penguin", listOf("penguins"), TwentyCategory.ANIMAL)
        assertTrue(TwentyQuestions.names("Is it a penguin?", penguin))
        assertFalse(TwentyQuestions.names("Does it swim?", penguin))
        var game = TwentyQuestions.start(secret = 3)
        game = game.ask("Does it swim?", TwentyAnswer.YES)!!
        assertEquals(19, game.questionsLeft)
        assertEquals(GameOutcome.WIN, game.ask("Is it a penguin?", TwentyAnswer.YES, guessed = true)!!.outcome)
        repeat(19) { game = game.ask("Question $it?", TwentyAnswer.NO)!! }
        assertEquals(GameOutcome.LOSS, game.outcome)
        assertNull(game.ask("More?", TwentyAnswer.NO))
        assertEquals(game, TwentyQuestions.decode(game.encode()))
        assertEquals(GameOutcome.LOSS, TwentyQuestions.start(1).giveUp().outcome)
    }

    @Test
    fun `secret banks have unique answers`() {
        assertEquals(RiddleBank.riddles.size, RiddleBank.riddles.map(Riddle::answer).toSet().size)
        assertEquals(TwentySecrets.secrets.size, TwentySecrets.secrets.map(TwentySecret::name).toSet().size)
        assertTrue(RiddleBank.riddles.all { riddle -> !riddle.fallback.lowercase().contains(riddle.answer) })
    }
}
