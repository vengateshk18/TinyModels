package com.ai.tinymodels.feature.home

import org.junit.Assert.assertEquals
import org.junit.Test

class StreakTest {

    @Test
    fun `consecutive active days ending today count`() {
        assertEquals(3, Streak.current(listOf(1, 1, 1)))
    }

    @Test
    fun `a gap breaks the streak`() {
        assertEquals(2, Streak.current(listOf(1, 0, 1, 1)))
    }

    @Test
    fun `no activity gives zero`() {
        assertEquals(0, Streak.current(listOf(0, 0, 0)))
        assertEquals(0, Streak.current(emptyList()))
    }

    @Test
    fun `an empty today keeps yesterday's streak alive`() {
        assertEquals(2, Streak.current(listOf(1, 1, 0)))
    }

    @Test
    fun `an empty today and yesterday gives zero`() {
        assertEquals(0, Streak.current(listOf(1, 0, 0)))
    }
}
