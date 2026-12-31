package com.ai.tinymodels.domain.daily

import java.time.LocalTime
import java.time.ZonedDateTime

/** When the user wants the daily papers; [key] is stored and must never change. */
enum class DigestTime(val key: String, val time: LocalTime) {
    MORNING("morning", LocalTime.of(9, 0)),
    AFTERNOON("afternoon", LocalTime.of(14, 0)),
    EVENING("evening", LocalTime.of(19, 0));

    companion object {
        fun from(key: String?): DigestTime = entries.firstOrNull { it.key == key } ?: MORNING
    }
}

/** The daily games, one reminder every three hours after the morning papers. [key] is stored and must never change. */
enum class DailyGame(val key: String, val time: LocalTime) {
    CONNECT_FOUR("connect_four", LocalTime.of(12, 0)),
    CHESS("chess", LocalTime.of(15, 0)),
    WORD("word", LocalTime.of(18, 0));

    companion object {
        fun from(key: String?): DailyGame = entries.firstOrNull { it.key == key } ?: CONNECT_FOUR
    }
}

object DailySchedule {
    /** The next moment strictly after [now] when a local clock shows [time]. */
    fun next(now: ZonedDateTime, time: LocalTime): ZonedDateTime {
        val today = now.toLocalDate().atTime(time).atZone(now.zone)
        return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
    }
}
