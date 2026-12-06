package com.kimi.englishlessonapp.reminder

import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderTimeTest {
    private val warsaw = ZoneId.of("Europe/Warsaw")
    private val newYork = ZoneId.of("America/New_York")

    private fun instant(zone: ZoneId, text: String): Instant =
        LocalDateTime.parse(text).atZone(zone).toInstant()

    @Test
    fun normalizesClockStringsToTwoDigitHourMinute() {
        assertEquals("19:00", ReminderTime.normalize("19:00"))
        assertEquals("07:05", ReminderTime.normalize("7:5"))
        assertEquals("23:59", ReminderTime.normalize("23:59:30"))
        assertNull(ReminderTime.normalize("not a time"))
        assertNull(ReminderTime.normalize(null))
    }

    @Test
    fun parseFallsBackToTheDefault() {
        assertEquals(LocalTime.of(19, 0), ReminderTime.parse("nonsense"))
        assertEquals(LocalTime.of(6, 30), ReminderTime.parse("06:30"))
    }

    @Test
    fun selectsTodayWhenTheClockTimeIsStillAhead() {
        val now = instant(warsaw, "2026-09-14T08:00:00")
        val next = ReminderTime.nextTrigger(now, LocalTime.of(19, 0), warsaw)
        assertEquals(instant(warsaw, "2026-09-14T19:00:00"), next)
    }

    @Test
    fun rollsToTomorrowWhenTheClockTimeHasPassed() {
        val now = instant(warsaw, "2026-09-14T20:00:00")
        val next = ReminderTime.nextTrigger(now, LocalTime.of(19, 0), warsaw)
        assertEquals(instant(warsaw, "2026-09-15T19:00:00"), next)
    }

    @Test
    fun usesTheNextInstantWhenNowIsExactlyTheTarget() {
        val now = instant(warsaw, "2026-09-14T19:00:00")
        val next = ReminderTime.nextTrigger(now, LocalTime.of(19, 0), warsaw)
        assertEquals(instant(warsaw, "2026-09-15T19:00:00"), next)
    }

    @Test
    fun survivesTheWarsawSpringForwardDstGap() {
        // 2026-03-29 02:00 -> 03:00 in Warsaw. A 02:30 reminder does not exist that day; the zone
        // rules shift it forward by the gap (to 03:30 local) rather than failing or repeating.
        val now = instant(warsaw, "2026-03-28T20:00:00")
        val next = ReminderTime.nextTrigger(now, LocalTime.of(2, 30), warsaw)
        val expected = LocalDateTime.parse("2026-03-29T03:30:00").atZone(warsaw).toInstant()
        assertEquals(expected, next)
    }

    @Test
    fun keepsWallClockAcrossTheNewYorkFallBackOverlap() {
        // 2026-11-01 02:00 falls back to 01:00. A 01:30 reminder resolves to the earlier offset and
        // still fires once, at the chosen wall-clock time.
        val now = instant(newYork, "2026-10-31T20:00:00")
        val next = ReminderTime.nextTrigger(now, LocalTime.of(1, 30), newYork)
        val expected = LocalDateTime.parse("2026-11-01T01:30:00").atZone(newYork).toInstant()
        assertEquals(expected, next)
    }

    @Test
    fun delayIsNeverNegative() {
        val now = instant(warsaw, "2026-09-14T20:00:00")
        assertEquals(23 * 60 * 60 * 1000L, ReminderTime.delayMillis(now, LocalTime.of(19, 0), warsaw))
    }
}
