package com.ai.tinymodels.domain.games

import com.ai.tinymodels.domain.games.LetterMark.ABSENT
import com.ai.tinymodels.domain.games.LetterMark.CORRECT
import com.ai.tinymodels.domain.games.LetterMark.PRESENT
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordGameTest {
    @Test
    fun `letters are scored with duplicate letters counted once`() {
        assertEquals(listOf(CORRECT, CORRECT, CORRECT, CORRECT, CORRECT), WordGame.score("crane", "crane"))
        assertEquals(listOf(ABSENT, PRESENT, PRESENT, ABSENT, PRESENT), WordGame.score("apple", "sleep"))
        // Only one L in the secret: the exact match wins and the other Ls are absent.
        assertEquals(listOf(ABSENT, ABSENT, CORRECT, ABSENT, CORRECT), WordGame.score("salty", "lolly"))
        assertEquals(listOf(ABSENT, CORRECT, CORRECT, ABSENT, ABSENT), WordGame.score("plant", "llama"))
    }

    @Test
    fun `guesses must be five letters, new and made while playing`() {
        val game = WordGame.start("plant")
        assertNull(game.guess("pla"))
        assertNull(game.guess("pl4nt"))
        val first = game.guess("Stone")!!
        assertEquals(listOf("stone"), first.guesses)
        assertNull(first.guess("stone"))
        assertEquals(WordStatus.WON, first.guess("plant")!!.status)
        assertNull(first.guess("plant")!!.guess("other"))
    }

    @Test
    fun `six misses lose the game`() {
        var game = WordGame.start("plant")
        listOf("stone", "crane", "light", "moist", "dough", "fuzzy").forEach { game = game.guess(it)!! }
        assertEquals(WordStatus.LOST, game.status)
        assertEquals(GameOutcome.LOSS, game.outcome)
    }

    @Test
    fun `keyboard keeps the best mark seen for each letter`() {
        val game = WordGame.start("plant").guess("lapse")!!.guess("plaid")!!
        assertEquals(CORRECT, game.keyboard['p'])
        assertEquals(CORRECT, game.keyboard['l'])
        assertEquals(ABSENT, game.keyboard['s'])
        assertNull(game.keyboard['z'])
    }

    @Test
    fun `letter hints reveal unknown positions first`() {
        val game = WordGame.start("plant").guess("plaid")!!
        val hint = game.nextLetterHint()!!
        assertEquals(WordHint.Letter(3, 'n'), hint)
        assertEquals(WordHint.Letter(4, 't'), game.withHint(hint).nextLetterHint())
    }

    @Test
    fun `game state round trips with hints`() {
        val game = WordGame.start("plant").guess("stone")!!.withHint(WordHint.Clue("A green thing."))
            .withHint(WordHint.Letter(0, 'p'))
        assertEquals(game, WordGame.decode(game.encode()))
    }

    @Test
    fun `model clues may not reveal the word`() {
        assertEquals("It grows in soil.", WordPrompt.clean("**Hint:** It grows in soil.", "plant"))
        assertNull(WordPrompt.clean("The word is PLANT.", "plant"))
        assertNull(WordPrompt.clean("   ", "plant"))
        assertEquals("One. Two.", WordPrompt.clean("One. Two. Three. Four.", "plant"))
        assertTrue(WordPrompt.hint("plant", listOf("It is green.")).contains("It is green."))
    }

    @Test
    fun `secret words come from the bundled five letter list`() {
        val word = WordList.pick(Random(7))
        assertEquals(5, word.length)
        assertTrue(WordList.words.all { it.length == 5 && it.all(Char::isLowerCase) })
        assertFalse(WordList.words.isEmpty())
    }

    @Test
    fun `a bonus hint is offered only after the free ones and survives saving`() {
        var game = WordGame.start("plant")
        assertEquals(3, game.hintsLeft)
        assertFalse(game.canEarnHint)
        repeat(3) { game = game.withHint(game.nextLetterHint()!!) }
        assertEquals(0, game.hintsLeft)
        assertTrue(game.canEarnHint)
        game = WordGame.decode(game.withBonusHint().encode())
        assertEquals(1, game.hintsLeft)
        assertFalse(game.canEarnHint)
        game = game.withHint(game.nextLetterHint()!!).withBonusHint()
        game = game.withHint(game.nextLetterHint()!!)
        assertEquals(0, game.hintsLeft)
        assertFalse("Every letter is known", game.canEarnHint)
    }

    @Test
    fun `games saved before bonus hints still open and finished games offer none`() {
        val old = WordGame.decode("""{"secret":"plant","guesses":["plant"],"hints":[]}""")
        assertEquals(0, old.bonusHints)
        assertFalse(old.canEarnHint)
    }

    @Test
    fun `the word of the day is the same for everyone and does not repeat within a year`() {
        val start = java.time.LocalDate.of(2026, 12, 24)
        val year = (0L until 365L).map { WordList.daily(start.plusDays(it)) }
        assertEquals(365, year.distinct().size)
        assertEquals(WordList.daily(start), WordList.daily(start))
        assertEquals(start, DailyWord.date(DailyWord.id(start)))
        assertEquals(null, DailyWord.date("new"))
        assertEquals(null, DailyWord.date("daily-tomorrow"))
    }
}
