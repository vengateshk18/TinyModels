package com.ai.tinymodels.core.inference.tools.calculator

import java.time.Clock
import java.time.DateTimeException
import java.time.LocalDate
import java.time.Period
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Day counts between dates and date arithmetic, in the phone's own calendar day. */
internal class DateCalculation(private val clock: Clock) {
    private val today: LocalDate get() = LocalDate.now(clock)

    fun tryEvaluate(text: String): String? {
        val input = text.trim().lowercase().replace(Regex("\\s+"), " ")
        UNTIL.matchEntire(input)?.let { return difference(today, date(it.groupValues[1])) }
        SINCE.matchEntire(input)?.let { return difference(date(it.groupValues[1]), today) }
        BETWEEN.matchEntire(input)?.let { return difference(date(it.groupValues[1]), date(it.groupValues[2])) }
        FROM_TO.matchEntire(input)?.let { match ->
            val start = tryDate(match.groupValues[1])
            val end = tryDate(match.groupValues[2])
            if (start != null && end != null) return difference(start, end)
        }
        SHIFT.matchEntire(input)?.let { match ->
            val start = tryDate(match.groupValues[1]) ?: return@let
            return shift(start, match.groupValues[2] == "+", match.groupValues[3].toLong(), match.groupValues[4])
        }
        MINUS.matchEntire(input)?.let { match ->
            val end = tryDate(match.groupValues[1])
            val start = tryDate(match.groupValues[2])
            if (start != null && end != null) return difference(start, end)
        }
        return tryDate(input)?.let(::describe)
    }

    private fun date(text: String): LocalDate =
        tryDate(text) ?: throw CalcException("\"$text\" is not a date I can read; use YYYY-MM-DD")

    /** Null when [text] is not written as a date; throws when it is one that does not exist. */
    private fun tryDate(text: String): LocalDate? {
        val value = text.trim().trimEnd('.', ',')
        when (value) {
            "today", "now" -> return today
            "tomorrow" -> return today.plusDays(1)
            "yesterday" -> return today.minusDays(1)
        }
        ISO.matchEntire(value)?.let { return build(it.groupValues[1], it.groupValues[2], it.groupValues[3], value) }
        DAY_MONTH_YEAR.matchEntire(value)?.let { match ->
            val month = month(match.groupValues[2]) ?: return null
            return build(match.groupValues[3], month.toString(), match.groupValues[1], value)
        }
        MONTH_DAY_YEAR.matchEntire(value)?.let { match ->
            val month = month(match.groupValues[1]) ?: return null
            return build(match.groupValues[3], month.toString(), match.groupValues[2], value)
        }
        return null
    }

    private fun build(year: String, month: String, day: String, original: String): LocalDate = try {
        LocalDate.of(year.toInt(), month.toInt(), day.toInt())
    } catch (invalid: DateTimeException) {
        throw CalcException("$original is not a real date")
    }

    private fun month(name: String): Int? {
        val key = name.trimEnd('.')
        if (key.length < 3) return null
        val index = MONTHS.indexOfFirst { it.startsWith(key) }
        return if (index >= 0) index + 1 else null
    }

    private fun difference(first: LocalDate, second: LocalDate): String {
        val (start, end) = if (second.isBefore(first)) second to first else first to second
        val days = ChronoUnit.DAYS.between(start, end)
        val details = buildList {
            if (days >= 7) {
                val weeks = days / 7
                val rest = days % 7
                add(count(weeks, "week") + if (rest > 0) " and ${count(rest, "day")}" else "")
            }
            val period = Period.between(start, end)
            if (period.years > 0 || period.months > 0) add(periodText(period))
        }
        val suffix = if (details.isEmpty()) "" else " (${details.joinToString(", or ")})"
        return "From $start to $end: ${count(days, "day")}$suffix."
    }

    private fun periodText(period: Period): String {
        val parts = listOfNotNull(
            period.years.takeIf { it > 0 }?.let { count(it.toLong(), "year") },
            period.months.takeIf { it > 0 }?.let { count(it.toLong(), "month") },
            period.days.takeIf { it > 0 }?.let { count(it.toLong(), "day") },
        )
        return if (parts.size == 1) parts[0] else parts.dropLast(1).joinToString(", ") + " and " + parts.last()
    }

    private fun shift(start: LocalDate, forward: Boolean, amount: Long, unit: String): String {
        val signed = if (forward) amount else -amount
        val unitName = unit.removeSuffix("s")
        val result = when (unitName) {
            "day" -> start.plusDays(signed)
            "week" -> start.plusWeeks(signed)
            "month" -> start.plusMonths(signed)
            else -> start.plusYears(signed)
        }
        return "$start ${if (forward) "+" else "-"} ${count(amount, unitName)} = $result (${weekday(result)})"
    }

    private fun describe(date: LocalDate): String {
        val days = ChronoUnit.DAYS.between(today, date)
        val relation = when {
            days == 0L -> "today"
            days > 0 -> "${count(days, "day")} after today ($today)"
            else -> "${count(-days, "day")} before today ($today)"
        }
        return "$date is a ${weekday(date)}, $relation."
    }

    private fun weekday(date: LocalDate) = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

    private fun count(value: Long, unit: String) = "$value ${if (value == 1L) unit else unit + "s"}"

    private companion object {
        private val MONTHS = listOf(
            "january", "february", "march", "april", "may", "june",
            "july", "august", "september", "october", "november", "december"
        )
        private const val DATE = "(today|tomorrow|yesterday|now|\\d{4}-\\d{1,2}-\\d{1,2}|" +
            "\\d{1,2}(?:st|nd|rd|th)? [a-z]+\\.?,? \\d{4}|[a-z]+\\.? \\d{1,2}(?:st|nd|rd|th)?,? \\d{4})"
        private val ISO = Regex("(\\d{4})-(\\d{1,2})-(\\d{1,2})")
        private val DAY_MONTH_YEAR = Regex("(\\d{1,2})(?:st|nd|rd|th)? ([a-z]+)\\.?,? (\\d{4})")
        private val MONTH_DAY_YEAR = Regex("([a-z]+)\\.? (\\d{1,2})(?:st|nd|rd|th)?,? (\\d{4})")
        private val UNTIL = Regex("(?:how many )?days? (?:until|till|to|left until) $DATE")
        private val SINCE = Regex("(?:how many )?days? since $DATE")
        private val BETWEEN = Regex("(?:(?:how many |number of )?days? )?between $DATE and $DATE")
        private val FROM_TO = Regex("(?:(?:how many )?days? )?(?:from )?$DATE (?:to|until|till) $DATE")
        private val SHIFT = Regex("$DATE ?([+-]) ?(\\d+) (days?|weeks?|months?|years?)")
        private val MINUS = Regex("$DATE ?- ?$DATE")
    }
}
