package com.kimi.reminderapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepeatIntervalsTest {
    @Test
    fun presetsAreTheLockedFour() {
        assertEquals(listOf(15, 30, 60, 120), RepeatIntervals.PRESETS)
        assertTrue(RepeatIntervals.isPreset(120))
        assertFalse(RepeatIntervals.isPreset(45))
    }

    @Test
    fun defaultRepeatIntervalIsTwoHours() {
        assertEquals(120, RepeatIntervals.DEFAULT_MINUTES)
        assertEquals(120, ReminderSchedule.DEFAULT_REPEAT_INTERVAL_MINUTES)
    }

    @Test
    fun parsesValidCustomInterval() {
        assertEquals(45, RepeatIntervals.parseIntervalOrNull(" 45 "))
        assertEquals(5, RepeatIntervals.parseIntervalOrNull("5"))
        assertEquals(1440, RepeatIntervals.parseIntervalOrNull("1440"))
    }

    @Test
    fun rejectsBlankNonNumericAndOutOfRange() {
        assertNull(RepeatIntervals.parseIntervalOrNull(""))
        assertNull(RepeatIntervals.parseIntervalOrNull("abc"))
        assertNull(RepeatIntervals.parseIntervalOrNull("4"))
        assertNull(RepeatIntervals.parseIntervalOrNull("1441"))
        assertNull(RepeatIntervals.parseIntervalOrNull("-30"))
    }

    @Test
    fun validityMirrorsParsing() {
        assertTrue(RepeatIntervals.isValidInterval("30"))
        assertFalse(RepeatIntervals.isValidInterval("nope"))
    }
}
