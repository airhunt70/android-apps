package com.kimi.reminderapp.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TodoChipsTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 9, 11)

    private fun millis(date: LocalDate): Long =
        date.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun undatedTaskHasNoChip() {
        assertNull(TodoChips.classify(null, null, today, zone))
    }

    @Test
    fun hardDueInPastIsOverdue() {
        assertEquals(
            TodoChip.DUE_OVERDUE,
            TodoChips.classify(millis(today.minusDays(1)), null, today, zone),
        )
    }

    @Test
    fun hardDueTodayAndTomorrow() {
        assertEquals(TodoChip.DUE_TODAY, TodoChips.classify(millis(today), null, today, zone))
        assertEquals(
            TodoChip.DUE_TOMORROW,
            TodoChips.classify(millis(today.plusDays(1)), null, today, zone),
        )
    }

    @Test
    fun hardDueFurtherOutIsLater() {
        assertEquals(
            TodoChip.DUE_LATER,
            TodoChips.classify(millis(today.plusDays(5)), null, today, zone),
        )
    }

    @Test
    fun hardDueTakesPrecedenceOverSoftDue() {
        assertEquals(
            TodoChip.DUE_TODAY,
            TodoChips.classify(millis(today), millis(today.plusDays(30)), today, zone),
        )
    }

    @Test
    fun softDueWithinAWeekIsAimThisWeek() {
        assertEquals(
            TodoChip.AIM_THIS_WEEK,
            TodoChips.classify(null, millis(today.plusDays(3)), today, zone),
        )
    }

    @Test
    fun softDueBeyondAWeekIsAimLater() {
        assertEquals(
            TodoChip.AIM_LATER,
            TodoChips.classify(null, millis(today.plusDays(10)), today, zone),
        )
    }
}
