package com.ai.tinymodels.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    @Test
    fun `phones get one column, sideways phones and upright tablets two, wide tablets three`() {
        assertEquals(1, homeColumnCount(412f, 1f))
        assertEquals(2, homeColumnCount(834f, 1f))
        assertEquals(2, homeColumnCount(720f, 1f))
        assertEquals(3, homeColumnCount(1200f, 1f))
    }

    @Test
    fun `large text gets wider columns instead of broken words`() {
        assertEquals(2, homeColumnCount(1200f, 1.5f))
        assertEquals(1, homeColumnCount(720f, 1.5f))
    }

    @Test
    fun `every card is shown exactly once in every layout and the question box comes first`() {
        for (count in 1..3) {
            val columns = homeCards(count)
            assertEquals(count, columns.size)
            assertEquals(HomeCard.entries.toSet(), columns.flatten().toSet())
            assertEquals(HomeCard.entries.size, columns.flatten().size)
            assertEquals(HomeCard.HERO, columns.first().first())
            assertTrue("The ad is never above something useful", columns.any { it.last() == HomeCard.AD })
        }
    }

    @Test
    fun `a phone shows creating first, then today, then what was done and what is here`() {
        assertEquals(
            listOf("HERO", "IMAGE", "CHALLENGE", "PAPER", "WEEK", "GAMES", "MODELS", "ADVISORY", "DEVICE", "AD"),
            homeCards(1).single().map { it.name }
        )
    }

    @Test
    fun `Tiny changes sides from card to card, in every layout`() {
        for (count in 1..3) {
            for (column in homeCards(count)) {
                val sides = column.filter { it in listOf(HomeCard.HERO, HomeCard.IMAGE, HomeCard.CHALLENGE) }.map { tinyAtStart(it, count) }
                assertTrue("$count columns: $sides", sides.zipWithNext().all { (a, b) -> a != b })
            }
        }
    }

    @Test
    fun `two Tinys never stand next to each other across columns`() {
        // The first card of the first column has Tiny at its end, so the card beside it must not start with one.
        for (count in 2..3) assertFalse(tinyAtStart(HomeCard.HERO, count) || tinyAtStart(HomeCard.IMAGE, count))
    }

    @Test
    fun `the menu moves to the side when there is room beside the content`() {
        assertFalse(usesSideMenu(412))
        assertTrue(usesSideMenu(914))
        assertTrue(usesSideMenu(800))
    }
}
