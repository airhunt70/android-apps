package com.kimi.reminderapp.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyReviewDecisionTest {
    private val zone = ZoneId.of("UTC")

    private fun millis(date: LocalDate, hour: Int = 20): Long =
        date.atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun postsWhenNeverReviewed() {
        assertTrue(DailyReviewDecision.shouldPost(null, millis(LocalDate.of(2026, 9, 12)), zone))
    }

    @Test
    fun skipsWhenAlreadyReviewedToday() {
        val now = millis(LocalDate.of(2026, 9, 12), 20)
        val lastReview = millis(LocalDate.of(2026, 9, 12), 8)
        assertFalse(DailyReviewDecision.shouldPost(lastReview, now, zone))
    }

    @Test
    fun postsAfterDayRollover() {
        val now = millis(LocalDate.of(2026, 9, 13), 20)
        val lastReview = millis(LocalDate.of(2026, 9, 12), 20)
        assertTrue(DailyReviewDecision.shouldPost(lastReview, now, zone))
    }

    @Test
    fun skipsWhenLastReviewIsLaterSameDay() {
        val now = millis(LocalDate.of(2026, 9, 12), 19)
        val lastReview = millis(LocalDate.of(2026, 9, 12), 21)
        assertFalse(DailyReviewDecision.shouldPost(lastReview, now, zone))
    }

    @Test
    fun snapshotIsCapturedBeforeTheStaleRowSweep() = runBlocking {
        val order = mutableListOf<String>()
        val snapshot = DailyReviewDecision.snapshotBeforeSweep(
            captureReviewSnapshot = {
                order += "capture"
                7
            },
            sweepStaleRows = { order += "sweep" },
        )

        assertEquals(listOf("capture", "sweep"), order)
        assertEquals(7, snapshot)
    }
}
