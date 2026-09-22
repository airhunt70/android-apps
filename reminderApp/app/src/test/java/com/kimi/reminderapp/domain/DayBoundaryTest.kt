package com.kimi.reminderapp.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class DayBoundaryTest {
    private val zone = ZoneId.of("UTC")

    @Test
    fun startOfDayIsLocalMidnight() {
        val date = LocalDate.of(2026, 9, 11)
        val atMidnight = Instant.ofEpochMilli(DayBoundary.startOfDayMillis(date, zone)).atZone(zone)
        assertEquals(date, atMidnight.toLocalDate())
        assertEquals(0, atMidnight.hour)
        assertEquals(0, atMidnight.minute)
        assertEquals(0, atMidnight.second)
        assertEquals(0, atMidnight.nano)
    }

    @Test
    fun dateOfRoundTripsStartOfDay() {
        val date = LocalDate.of(2026, 9, 11)
        assertEquals(date, DayBoundary.dateOf(DayBoundary.startOfDayMillis(date, zone), zone))
    }
}
