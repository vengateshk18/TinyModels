package com.ai.tinymodels.domain.games

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameHintsTest {
    private val penguin = TwentySecrets.secrets.indexOfFirst { it.name == "penguin" }
    private val iceCream = TwentySecrets.secrets.indexOfFirst { it.name == "ice cream" }

    @Test fun `twenty questions reveals one letter per hint and never the whole word`() {
        val start = TwentyQuestions.start(penguin)
        assertEquals("_ _ _ _ _ _ _", start.letters)
        assertEquals("P _ _ _ _ _ _", start.withHint().letters)
        assertEquals("P E _ _ _ _ _", start.withHint().withHint().letters)
        var game = start
        while (game.canHint) game = game.withHint()
        assertTrue(game.letters, '_' in game.letters)
        assertEquals(game, game.withHint())
        assertEquals("I C _   _ _ _ _ _", TwentyQuestions.start(iceCream).withHint().withHint().letters)
        assertEquals(20, game.questionsLeft)
    }

    @Test fun `hints of twenty questions are saved and old games still open`() {
        val game = TwentyQuestions.start(penguin).withHint()
        assertEquals(game, TwentyQuestions.decode(game.encode()))
        assertEquals(0, TwentyQuestions.decode("""{"secret":3,"gaveUp":false,"turns":[]}""").hints)
        assertFalse(game.giveUp().canHint)
    }

    private val question = QuizQuestion(QuizKind.SUMMARY, "?", listOf("a", "b", "c", "d"), 2, "p")
    private val quiz = PaperQuizGame(listOf(question, question))

    @Test fun `a quiz hint removes two wrong answers of this question only`() {
        val hinted = quiz.withHint(Random(1))
        assertEquals(2, hinted.removed[0].size)
        assertFalse("the right one stays", 2 in hinted.removed[0])
        assertTrue(hinted.removed[1].isEmpty())
        assertTrue(quiz.canHint)
        assertFalse("one per question", hinted.canHint)
        assertEquals(hinted, hinted.withHint(Random(2)))
        assertNull("a removed answer cannot be chosen", hinted.answer(hinted.removed[0].first()))
        assertTrue(hinted.answer(2)!!.next().canHint)
        assertFalse(quiz.answer(1)!!.canHint)
    }

    @Test fun `quiz hints are saved and old games still open`() {
        val hinted = quiz.withHint(Random(1))
        assertEquals(hinted, PaperQuizGame.decode(hinted.encode()))
        val old = org.json.JSONObject(quiz.encode()).apply { getJSONArray("questions").let { all -> repeat(2) { all.getJSONObject(it).remove("removed") } } }
        assertEquals(quiz, PaperQuizGame.decode(old.toString()))
    }

    @Test fun `no word hint is free`() {
        val game = WordGame.start("crane")
        assertEquals(0, game.hintsLeft)
        assertTrue(game.canEarnHint)
        // A game saved when three were free.
        val old = game.copy(hints = List(3) { WordHint.Clue("$it") })
        assertTrue(old.canEarnHint)
        assertEquals("the earned one can be used", 1, old.withBonusHint().hintsLeft)
    }
}
