package com.ai.tinymodels.domain.daily

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

/** When the user wants the daily papers; [key] is stored and must never change. */
enum class DigestTime(val key: String, val time: LocalTime) {
    MORNING("morning", LocalTime.of(9, 0)),
    AFTERNOON("afternoon", LocalTime.of(14, 0)),
    EVENING("evening", LocalTime.of(19, 0));

    companion object {
        fun from(key: String?): DigestTime = entries.firstOrNull { it.key == key } ?: MORNING
    }
}

object DailySchedule {
    /** The challenge reminder comes late enough that most players had their chance to play first. */
    val CHALLENGE_TIME: LocalTime = LocalTime.of(18, 30)

    /** The next moment strictly after [now] when a local clock shows [time]. */
    fun next(now: ZonedDateTime, time: LocalTime): ZonedDateTime {
        val today = now.toLocalDate().atTime(time).atZone(now.zone)
        return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
    }
}

/**
 * Keeps one kind of reminder from becoming noise: at most one a day, and one a week once
 * [IGNORED_LIMIT] in a row were not opened.
 */
data class ReminderPace(val unanswered: Int = 0, val lastSent: LocalDate? = null) {
    fun allows(today: LocalDate): Boolean {
        val days = lastSent?.let { ChronoUnit.DAYS.between(it, today) } ?: return true
        // A clock that was wrong when the last one was sent must not silence reminders.
        if (days < 0) return true
        return days >= if (unanswered >= IGNORED_LIMIT) SLOW_DAYS else 1L
    }

    fun sent(today: LocalDate) = ReminderPace(unanswered + 1, today)

    fun opened() = copy(unanswered = 0)

    fun encode(): String = "$unanswered|${lastSent ?: ""}"

    companion object {
        private const val IGNORED_LIMIT = 3
        private const val SLOW_DAYS = 7L

        fun decode(text: String?): ReminderPace {
            val parts = text?.split('|')?.takeIf { it.size == 2 } ?: return ReminderPace()
            val unanswered = parts[0].toIntOrNull()?.takeIf { it >= 0 } ?: return ReminderPace()
            val lastSent = try {
                parts[1].takeIf(String::isNotEmpty)?.let(LocalDate::parse)
            } catch (_: DateTimeParseException) {
                return ReminderPace()
            }
            return ReminderPace(unanswered, lastSent)
        }
    }
}
