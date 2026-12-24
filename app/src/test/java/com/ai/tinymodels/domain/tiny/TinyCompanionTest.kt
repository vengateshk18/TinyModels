package com.ai.tinymodels.domain.tiny

import com.ai.tinymodels.domain.model.TinyLook
import com.ai.tinymodels.domain.model.TinyMotion
import com.ai.tinymodels.domain.model.TinyOutfit
import com.ai.tinymodels.domain.model.TinyShell
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TinyCompanionTest {
    private val day = TinyDay(hour = 10, date = LocalDate.of(2027, 3, 9), hasModel = true)

    @Test
    fun `the greeting fits the time of day`() {
        assertEquals(TinyLine.MORNING, tinyLines(day).first())
        assertEquals(TinyLine.AFTERNOON, tinyLines(day.copy(hour = 14)).first())
        assertEquals(TinyLine.EVENING, tinyLines(day.copy(hour = 19)).first())
        assertEquals(TinyLine.NIGHT, tinyLines(day.copy(hour = 2)).first())
    }

    @Test
    fun `what the phone needs comes before small talk`() {
        assertEquals(listOf(TinyLine.HOT, TinyLine.LOW_BATTERY), tinyLines(day.copy(hot = true, batteryLow = true)).take(2))
        val empty = tinyLines(day.copy(hasModel = false))
        assertEquals(TinyLine.NO_MODEL, empty.first())
        // Without a model none of the things that need one are suggested.
        assertTrue(empty.none { it.action in setOf(TinyAction.DOCUMENT, TinyAction.IMAGE, TinyAction.VOICE) })
    }

    @Test
    fun `the puzzle is offered until it is solved and then praised`() {
        assertTrue(TinyLine.CHALLENGE in tinyLines(day) && TinyLine.SOLVED !in tinyLines(day))
        val solved = tinyLines(day.copy(challengeSolved = true))
        assertTrue(TinyLine.SOLVED in solved && TinyLine.CHALLENGE !in solved)
    }

    @Test
    fun `only features nobody has tried yet are suggested`() {
        assertTrue(tinyLines(day).containsAll(listOf(TinyLine.DOCUMENT, TinyLine.IMAGE)))
        val known = tinyLines(day.copy(documents = 2, images = 1))
        assertTrue(TinyLine.DOCUMENT !in known && TinyLine.IMAGE !in known)
        assertFalse(TinyLine.IMAGE in tinyLines(day.copy(canPaint = false)))
    }

    @Test
    fun `a streak is mentioned from three days on and never a lost one`() {
        assertFalse(TinyLine.STREAK in tinyLines(day.copy(streak = 2)))
        assertTrue(TinyLine.STREAK in tinyLines(day.copy(streak = 3)))
        assertFalse(TinyLine.STREAK in tinyLines(day.copy(streak = 0)))
    }

    @Test
    fun `special days have their own greeting`() {
        assertEquals(TinyLine.HOLIDAYS, tinyLines(day.copy(date = LocalDate.of(2026, 12, 24))).first())
        assertEquals(TinyLine.NEW_YEAR, tinyLines(day.copy(date = LocalDate.of(2027, 1, 1))).first())
    }

    @Test
    fun `small talk changes from day to day and never repeats in a row`() {
        val days = (0L..6L).map { tinyLines(day.copy(date = day.date.plusDays(it))) }
        assertTrue(days.map { it.drop(1) }.toSet().size > 2)
        assertTrue(days.all { lines -> lines.size == lines.toSet().size && lines.size >= 5 })
    }

    @Test
    fun `outfits are earned by using the app and never by an unbroken streak`() {
        val nothing = TinyProgress()
        assertEquals(setOf(TinyOutfit.NONE, TinyOutfit.SPROUT, TinyOutfit.SCARF), TinyWardrobe.unlocked(nothing, day.date))
        assertTrue(TinyOutfit.GLASSES in TinyWardrobe.unlocked(nothing.copy(documents = 1), day.date))
        assertTrue(TinyOutfit.ARTIST in TinyWardrobe.unlocked(nothing.copy(images = 1), day.date))
        assertTrue(TinyOutfit.PARTY in TinyWardrobe.unlocked(nothing.copy(challenges = 1), day.date))
        assertTrue(TinyOutfit.BOW in TinyWardrobe.unlocked(nothing.copy(gamesWon = 3), day.date))
        assertTrue(TinyOutfit.BEANIE in TinyWardrobe.unlocked(nothing.copy(chats = 5), day.date))
        // Seven days in total, with gaps, is enough.
        assertTrue(TinyOutfit.CROWN in TinyWardrobe.unlocked(nothing.copy(activeDays = 7), day.date))
        assertFalse(TinyOutfit.CROWN in TinyWardrobe.unlocked(nothing.copy(activeDays = 6), day.date))
    }

    @Test
    fun `the red hat comes with the season`() {
        fun has(month: Int, date: Int) = TinyOutfit.SANTA in TinyWardrobe.unlocked(TinyProgress(), LocalDate.of(2026, month, date))
        assertTrue(has(12, 1) && has(12, 31) && has(1, 6))
        assertFalse(has(11, 30) || has(1, 7) || has(7, 1))
    }

    @Test
    fun `progress towards an outfit can be shown`() {
        assertEquals(2 to 5, TinyWardrobe.progress(TinyOutfit.BEANIE, TinyProgress(chats = 2)))
        assertEquals(5 to 5, TinyWardrobe.progress(TinyOutfit.BEANIE, TinyProgress(chats = 40)))
        assertEquals(null, TinyWardrobe.progress(TinyOutfit.SANTA, TinyProgress()))
    }

    @Test
    fun `the chosen look survives saving and bad data`() {
        val look = TinyLook(TinyShell.CORAL, TinyOutfit.CROWN, onHome = false, motion = TinyMotion.CALM)
        assertEquals(look, TinyLook.decode(look.encode()))
        assertEquals(TinyLook(), TinyLook.decode(null))
        assertEquals(TinyLook(), TinyLook.decode("%%%"))
        assertEquals(TinyLook(TinyShell.SKY), TinyLook.decode("sky,hat-from-the-future"))
    }
}
