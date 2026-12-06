package com.ai.tinymodels.feature.home

import com.ai.tinymodels.feature.home.model.DayActivityStats
import java.time.LocalDate

internal data class WeekActivityDay(val date: LocalDate, val activity: DayActivityStats)

internal fun selectedWeekActivityDay(end: LocalDate, days: List<DayActivityStats>, selectedEpochDay: Long?): WeekActivityDay? {
    if (days.isEmpty()) return null

    val lastDay = end.toEpochDay()
    val firstDay = lastDay - days.lastIndex
    val selected = selectedEpochDay?.takeIf { it in firstDay..lastDay } ?: lastDay
    return WeekActivityDay(LocalDate.ofEpochDay(selected), days[(selected - firstDay).toInt()])
}
