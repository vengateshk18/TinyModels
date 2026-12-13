package com.ai.tinymodels.domain.games

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperQuizTest {
    private val papers = (1..6).map { index ->
        QuizPaper("2601.0000$index", "Paper $index", "Summary $index. It improves small models.", upvotes = index * 10)
    }

    @Test
    fun `a quiz needs four papers`() {
        assertTrue(PaperQuizBuilder.build(papers.take(3), Random(1)).isEmpty())
    }

    @Test
    fun `local questions have four distinct options and a valid answer`() {
        val questions = PaperQuizBuilder.build(papers, Random(4))
        assertEquals(5, questions.size)
        questions.forEach { question ->
            assertEquals(4, question.options.size)
            assertEquals(4, question.options.toSet().size)
            assertTrue(question.answer in 0..3)
        }
        val summary = questions.first { it.kind == QuizKind.SUMMARY }
        val paper = papers.first { it.id == summary.paperId }
        assertEquals(paper.title, summary.options[summary.answer])
        assertEquals("Summary ${paper.id.last()}.", summary.prompt)
        val votes = questions.first { it.kind == QuizKind.UPVOTES }
        val best = votes.options.maxBy { title -> papers.first { it.title == title }.upvotes }
        assertEquals(best, votes.options[votes.answer])
    }

    @Test
    fun `model questions are parsed from a fixed format`() {
        val reply = """
            Question: What does the paper improve?
            A) Large servers
            B) Small models
            C) Databases
            D) Batteries
            Answer: B
        """.trimIndent()
        val question = QuizPrompt.parse(reply, "2601.00001")!!
        assertEquals(QuizKind.MODEL, question.kind)
        assertEquals("What does the paper improve?", question.prompt)
        assertEquals("Small models", question.options[question.answer])
        assertNull(QuizPrompt.parse("Question: Missing options\nAnswer: A", "x"))
        assertNull(QuizPrompt.parse(reply.replace("Answer: B", "Answer: E"), "x"))
        assertTrue(QuizPrompt.question(papers.first()).contains("Summary 1."))
    }

    @Test
    fun `quiz scoring records each answer once and needs sixty percent to win`() {
        val questions = PaperQuizBuilder.build(papers, Random(2))
        var game = PaperQuizGame(questions)
        questions.forEachIndexed { index, question ->
            val choice = if (index < 3) question.answer else (question.answer + 1) % 4
            game = game.answer(choice)!!
            assertNull(game.answer(choice))
            game = game.next()
        }
        assertTrue(game.finished)
        assertEquals(3, game.score)
        assertEquals(GameOutcome.WIN, game.outcome)
        assertEquals(game, PaperQuizGame.decode(game.encode()))
    }

    @Test
    fun `stored sessions decode to the player's outcome`() {
        assertEquals(GameOutcome.WIN, GameOutcomes.of(GameKind.XO, "X", "03142"))
        assertEquals(GameOutcome.IN_PROGRESS, GameOutcomes.of(GameKind.CONNECT_FOUR, "first", "3"))
        assertEquals(GameOutcome.WIN, GameOutcomes.of(GameKind.CONNECT_FOUR, "first", "0616263"))
        assertEquals(GameOutcome.LOSS,
            GameOutcomes.of(GameKind.WORDS, "", WordGame.start("plant").let { game ->
                listOf("stone", "crane", "light", "moist", "dough", "fuzzy").fold(game) { g, w -> g.guess(w)!! }
            }.encode()))
        assertEquals(GameOutcome.IN_PROGRESS, GameOutcomes.of(GameKind.RIDDLES, "", "not json"))
    }
}
