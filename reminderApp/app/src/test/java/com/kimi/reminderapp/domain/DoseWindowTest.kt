package com.kimi.reminderapp.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DoseWindowTest {
    private val scheduled = 1_000_000L
    private val twoHours = 120

    @Test
    fun progressIsZeroAtWindowStart() {
        assertEquals(0f, DoseWindow.progress(scheduled, twoHours, scheduled), 0.0001f)
    }

    @Test
    fun progressIsHalfAtMidpoint() {
        val halfWindow = scheduled + 60 * 60_000L
        assertEquals(0.5f, DoseWindow.progress(scheduled, twoHours, halfWindow), 0.0001f)
    }

    @Test
    fun progressClampsToOnePastWindowEnd() {
        val longAfter = scheduled + 10 * 60 * 60_000L
        assertEquals(1f, DoseWindow.progress(scheduled, twoHours, longAfter), 0.0001f)
    }

    @Test
    fun progressClampsToZeroBeforeStart() {
        val before = scheduled - 60_000L
        assertEquals(0f, DoseWindow.progress(scheduled, twoHours, before), 0.0001f)
    }

    @Test
    fun nonPositiveWindowIsSafe() {
        assertEquals(0f, DoseWindow.progress(scheduled, 0, scheduled + 60_000L), 0.0001f)
        assertFalse(DoseWindow.isWithinWindow(scheduled, 0, scheduled))
        assertFalse(DoseWindow.isOverdue(scheduled, 0, scheduled))
    }

    @Test
    fun withinWindowIncludesBoundaryAndRejectsAfter() {
        val boundary = scheduled + twoHours * 60_000L
        assertTrue(DoseWindow.isWithinWindow(scheduled, twoHours, boundary))
        assertTrue(DoseWindow.isWithinWindow(scheduled, twoHours, scheduled))
        assertFalse(DoseWindow.isWithinWindow(scheduled, twoHours, boundary + 1))
    }

    @Test
    fun overdueIsStrictlyPastWindowEnd() {
        val boundary = scheduled + twoHours * 60_000L
        assertFalse(DoseWindow.isOverdue(scheduled, twoHours, boundary))
        assertTrue(DoseWindow.isOverdue(scheduled, twoHours, boundary + 1))
    }
}
