package com.ai.tinymodels.domain.daily

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyScheduleTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val nine = LocalTime.of(9, 0)

    private fun at(text: String) = ZonedDateTime.of(java.time.LocalDateTime.parse(text), berlin)

    @Test
    fun `the next run is later today when the time has not passed`() {
        assertEquals(at("2026-12-24T09:00"), DailySchedule.next(at("2026-12-24T07:30"), nine))
    }

    @Test
    fun `the next run is tomorrow once the time has passed or is exactly now`() {
        assertEquals(at("2026-12-25T09:00"), DailySchedule.next(at("2026-12-24T09:00"), nine))
        assertEquals(at("2026-12-25T09:00"), DailySchedule.next(at("2026-12-24T23:59"), nine))
    }

    @Test
    fun `the run stays at the same local time across a clock change`() {
        // Clocks go forward on 28 March 2027 in Germany, so this day is 23 hours long.
        val next = DailySchedule.next(at("2027-03-27T10:00"), nine)
        assertEquals(at("2027-03-28T09:00"), next)
        assertEquals(22, java.time.Duration.between(at("2027-03-27T10:00"), next).toHours())
    }

    @Test
    fun `a local time skipped by the clock change still gets a run that day`() {
        val next = DailySchedule.next(at("2027-03-27T12:00"), LocalTime.of(2, 30))
        assertEquals(LocalDate.of(2027, 3, 28), next.toLocalDate())
    }

    @Test
    fun `an unknown saved time falls back to the morning`() {
        assertEquals(DigestTime.MORNING, DigestTime.from(null))
        assertEquals(DigestTime.MORNING, DigestTime.from("midnight"))
        assertEquals(DigestTime.EVENING, DigestTime.from("evening"))
    }

    @Test
    fun `one notification a day at most`() {
        val today = LocalDate.of(2026, 12, 24)
        assertTrue(ReminderPace().allows(today))
        assertFalse(ReminderPace().sent(today).allows(today))
        assertTrue(ReminderPace().sent(today).allows(today.plusDays(1)))
    }

    @Test
    fun `three ignored in a row slows down to one a week and opening one restores daily`() {
        val start = LocalDate.of(2026, 12, 21)
        val ignored = (0L..2L).fold(ReminderPace()) { pace, day -> pace.sent(start.plusDays(day)) }
        assertFalse(ignored.allows(start.plusDays(3)))
        assertFalse(ignored.allows(start.plusDays(8)))
        assertTrue(ignored.allows(start.plusDays(9)))
        assertTrue(ignored.opened().allows(start.plusDays(3)))
        // Opening today's does not send a second one today.
        assertFalse(ignored.opened().allows(start.plusDays(2)))
    }

    @Test
    fun `a clock moved back never blocks reminders for long`() {
        val pace = ReminderPace().sent(LocalDate.of(2030, 1, 1))
        assertTrue(pace.allows(LocalDate.of(2026, 12, 24)))
    }

    @Test
    fun `pace survives being saved`() {
        val pace = ReminderPace().sent(LocalDate.of(2026, 12, 24)).sent(LocalDate.of(2026, 12, 25))
        assertEquals(pace, ReminderPace.decode(pace.encode()))
        assertEquals(ReminderPace(), ReminderPace.decode(null))
        assertEquals(ReminderPace(), ReminderPace.decode("nonsense"))
    }
}
