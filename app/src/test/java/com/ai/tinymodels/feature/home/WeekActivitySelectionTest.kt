package com.ai.tinymodels.feature.home

import com.ai.tinymodels.feature.home.model.DayActivityStats
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class WeekActivitySelectionTest {

    private val end = LocalDate.of(2026, 12, 5)
    private val today = DayActivityStats(messagesSent = 4, chatsUsed = 2, estimatedTokens = 8_420, repliesWithSources = 3)
    private val yesterday = DayActivityStats(messagesSent = 6, chatsUsed = 1, estimatedTokens = 120)
    private val days = listOf(
        DayActivityStats(messagesSent = 1), DayActivityStats(), DayActivityStats(messagesSent = 2),
        DayActivityStats(messagesSent = 3), DayActivityStats(), yesterday, today
    )

    @Test
    fun `tapping a day with no messages still selects that date and count`() {
        val selected = end.minusDays(2)

        assertEquals(WeekActivityDay(selected, DayActivityStats()), selectedWeekActivityDay(end, days, selected.toEpochDay()))
    }

    @Test
    fun `when a selected date leaves the window the readout shows today`() {
        val expired = end.minusDays(7).toEpochDay()

        assertEquals(WeekActivityDay(end, today), selectedWeekActivityDay(end, days, expired))
    }

    @Test
    fun `recap follows the selected day and defaults to today`() {
        assertEquals(WeekActivityDay(end, today), selectedWeekActivityDay(end, days, null))
        assertEquals(WeekActivityDay(end.minusDays(1), yesterday), selectedWeekActivityDay(end, days, end.toEpochDay() - 1))
    }
}
