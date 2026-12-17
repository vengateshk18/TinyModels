package com.ai.tinymodels.core.inference.tools.calculator

import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** "now in Tokyo", "9:30 London to Tokyo", "9am PST to IST". Daylight saving comes from java.time. */
internal class TimeZoneCalculation(private val clock: Clock) {

    fun tryEvaluate(text: String): String? {
        val original = text.trim().replace(Regex("\\s+"), " ")
        val lower = original.lowercase()
        NOW.matchEntire(lower)?.let { match ->
            return now(original.substring(match.groups[1]!!.range))
        }
        val time = TIME.find(lower)?.takeIf { it.range.first == 0 } ?: return null
        val written = time.value.trim()
        if (':' !in written && !Regex("am|pm|a\\.m\\.|p\\.m\\.|noon|midnight").containsMatchIn(written)) return null
        val rest = original.substring(time.range.last + 1).trim().replace(Regex("^in ", RegexOption.IGNORE_CASE), "")
        if (rest.isEmpty()) return null
        val at = parseTime(written)
        val split = Regex("\\s+(?:to|in|into)\\s+", RegexOption.IGNORE_CASE).findAll(rest).lastOrNull()
        return if (split == null) {
            convert(at, rest, zone(rest), HERE, clock.zone)
        } else {
            val sourceLabel = rest.substring(0, split.range.first)
            val targetLabel = rest.substring(split.range.last + 1)
            convert(at, sourceLabel, zone(sourceLabel), targetLabel, zone(targetLabel))
        }
    }

    private fun now(label: String): String {
        val zone = zone(label)
        val moment = ZonedDateTime.now(clock.withZone(zone))
        return "Now in ${label.trim()} (${describe(zone, moment.offset)}): ${moment.format(HOURS)}, " +
            "${weekday(moment.toLocalDate())} ${moment.toLocalDate()}."
    }

    private fun convert(time: LocalTime, sourceLabel: String, source: ZoneId, targetLabel: String, target: ZoneId): String {
        val start = ZonedDateTime.of(LocalDate.now(clock.withZone(source)), time, source)
        val end = start.withZoneSameInstant(target)
        val dayShift = ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate())
        val day = when (dayShift) {
            0L -> "the same day"
            1L -> "the next day"
            -1L -> "the previous day"
            else -> "on ${end.toLocalDate()}"
        }
        val where = if (targetLabel == HERE) "here" else "in ${targetLabel.trim()}"
        return "${start.format(HOURS)} in ${sourceLabel.trim()} (${describe(source, start.offset)}) is " +
            "${end.format(HOURS)} $where (${describe(target, end.offset)}), $day."
    }

    private fun parseTime(text: String): LocalTime {
        when (text) {
            "noon" -> return LocalTime.NOON
            "midnight" -> return LocalTime.MIDNIGHT
        }
        val match = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?").matchEntire(text)
            ?: throw CalcException("\"$text\" is not a time I can read")
        var hour = match.groupValues[1].toInt()
        val minute = match.groupValues[2].ifEmpty { "0" }.toInt()
        val meridiem = match.groupValues[3].replace(".", "")
        if (meridiem.isNotEmpty()) {
            if (hour !in 1..12) throw CalcException("\"$text\" is not a real time")
            hour = hour % 12 + if (meridiem == "pm") 12 else 0
        }
        if (hour > 23 || minute > 59) throw CalcException("\"$text\" is not a real time")
        return LocalTime.of(hour, minute)
    }

    private fun zone(label: String): ZoneId {
        val key = label.trim().lowercase().removePrefix("the ").trimEnd('.', '?')
        if (key in setOf("here", "local", "my time", "local time")) return clock.zone
        OFFSET.matchEntire(key)?.let { match ->
            if (match.groupValues[2].isEmpty()) return ZoneOffset.UTC
            val sign = if (match.groupValues[2] == "-") -1 else 1
            val hours = match.groupValues[3].toInt()
            val minutes = match.groupValues[4].ifEmpty { "0" }.toInt()
            if (hours > 14 || minutes > 59) throw CalcException("\"${label.trim()}\" is not a real UTC offset")
            return ZoneOffset.ofHoursMinutes(sign * hours, sign * minutes)
        }
        ABBREVIATIONS[key]?.let { return ZoneId.of(it) }
        PLACES[key]?.let { return ZoneId.of(it) }
        ZONE_IDS[key]?.let { return ZoneId.of(it) }
        CITIES[key]?.let { return ZoneId.of(it) }
        throw CalcException(
            "I don't know the time zone \"${label.trim()}\"; use a city like Tokyo, " +
                "a zone like Asia/Tokyo, or an offset like UTC+9"
        )
    }

    private fun describe(zone: ZoneId, offset: ZoneOffset): String {
        val offsetText = "UTC" + if (offset == ZoneOffset.UTC) "+00:00" else offset.id
        val name = if (zone is ZoneOffset) offsetText else zone.id
        return "$name, $offsetText"
    }

    private fun weekday(date: LocalDate) = date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)

    private companion object {
        private const val HERE = "\u0000here"
        private val HOURS = DateTimeFormatter.ofPattern("HH:mm")
        private val NOW = Regex("(?:what(?:'s| is) the )?(?:current |local )?(?:time|now|time now) in (.+)")
        private val TIME = Regex("(?:\\d{1,2}(?::\\d{2})?\\s*(?:am|pm|a\\.m\\.|p\\.m\\.)?|noon|midnight)(?=\\s|$)")
        private val OFFSET = Regex("(utc|gmt|z)(?:\\s*([+-])\\s*(\\d{1,2})(?::?(\\d{2}))?)?")

        private val ABBREVIATIONS = mapOf(
            "ist" to "Asia/Kolkata", "pst" to "America/Los_Angeles", "pdt" to "America/Los_Angeles",
            "pt" to "America/Los_Angeles", "mst" to "America/Denver", "mdt" to "America/Denver",
            "cst" to "America/Chicago", "cdt" to "America/Chicago", "est" to "America/New_York",
            "edt" to "America/New_York", "et" to "America/New_York", "bst" to "Europe/London",
            "cet" to "Europe/Paris", "cest" to "Europe/Paris", "eet" to "Europe/Athens",
            "jst" to "Asia/Tokyo", "kst" to "Asia/Seoul", "sgt" to "Asia/Singapore",
            "hkt" to "Asia/Hong_Kong", "aest" to "Australia/Sydney", "aedt" to "Australia/Sydney",
            "gst" to "Asia/Dubai", "pkt" to "Asia/Karachi", "wib" to "Asia/Jakarta",
        )

        /** Places people name that are not themselves zone ids. */
        private val PLACES = mapOf(
            "india" to "Asia/Kolkata", "chennai" to "Asia/Kolkata", "mumbai" to "Asia/Kolkata",
            "delhi" to "Asia/Kolkata", "new delhi" to "Asia/Kolkata", "bangalore" to "Asia/Kolkata",
            "bengaluru" to "Asia/Kolkata", "hyderabad" to "Asia/Kolkata", "pune" to "Asia/Kolkata",
            "coimbatore" to "Asia/Kolkata", "madurai" to "Asia/Kolkata",
            "san francisco" to "America/Los_Angeles", "seattle" to "America/Los_Angeles",
            "california" to "America/Los_Angeles", "washington" to "America/New_York",
            "washington dc" to "America/New_York", "boston" to "America/New_York",
            "miami" to "America/New_York", "dallas" to "America/Chicago", "houston" to "America/Chicago",
            "beijing" to "Asia/Shanghai", "china" to "Asia/Shanghai", "japan" to "Asia/Tokyo",
            "uk" to "Europe/London", "england" to "Europe/London", "germany" to "Europe/Berlin",
            "france" to "Europe/Paris", "spain" to "Europe/Madrid", "russia" to "Europe/Moscow",
            "uae" to "Asia/Dubai", "abu dhabi" to "Asia/Dubai", "sri lanka" to "Asia/Colombo",
            "nepal" to "Asia/Kathmandu", "australia" to "Australia/Sydney", "melbourne" to "Australia/Melbourne",
        )

        private val ZONE_IDS: Map<String, String> by lazy {
            ZoneId.getAvailableZoneIds().associateBy { it.lowercase() }
        }

        /** "new york" → America/New_York, from the last part of every zone id. */
        private val CITIES: Map<String, String> by lazy {
            ZoneId.getAvailableZoneIds()
                .filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") }
                .sorted()
                .associateBy { it.substringAfterLast('/').replace('_', ' ').lowercase() }
        }
    }
}
