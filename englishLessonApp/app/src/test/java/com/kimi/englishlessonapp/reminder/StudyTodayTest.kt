package com.kimi.englishlessonapp.reminder

import com.kimi.englishlessonapp.data.local.overlay.LessonProgress
import com.kimi.englishlessonapp.data.local.overlay.LessonStatus
import com.kimi.englishlessonapp.srs.Grade
import com.kimi.englishlessonapp.srs.ReviewLog
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyTodayTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private val today = LocalDate.parse("2026-09-14")
    private val now = today.atTime(20, 0).atZone(zone).toInstant()

    private fun logAt(date: LocalDate): ReviewLog = ReviewLog(
        cardKey = "core/lsn1/recognition/a",
        grade = Grade.GOOD,
        reviewedAt = date.atTime(12, 0).atZone(zone).toInstant(),
        priorIntervalDays = 0.0,
        nextIntervalDays = 1.0,
        ease = 2.5,
        elapsedDays = 0,
        scheduledDays = 1,
        stability = null,
        difficulty = null,
        isNewCard = false,
    )

    private fun progress(lastViewedAt: Instant? = null, completedAt: Instant? = null) = LessonProgress(
        packId = "core",
        lessonKey = "lsn1",
        status = LessonStatus.IN_PROGRESS,
        completedAt = completedAt,
        lastViewedAt = lastViewedAt,
    )

    @Test
    fun aReviewLoggedTodayCounts() {
        assertTrue(StudyToday.hasStudiedToday(listOf(logAt(today)), emptyList(), now, zone))
    }

    @Test
    fun aReviewFromYesterdayDoesNotCount() {
        assertFalse(StudyToday.hasStudiedToday(listOf(logAt(today.minusDays(1))), emptyList(), now, zone))
    }

    @Test
    fun alessonViewedTodayCounts() {
        val viewed = progress(lastViewedAt = today.atTime(9, 0).atZone(zone).toInstant())
        assertTrue(StudyToday.hasStudiedToday(emptyList(), listOf(viewed), now, zone))
    }

    @Test
    fun aLessonCompletedTodayCounts() {
        val done = progress(completedAt = today.atTime(9, 0).atZone(zone).toInstant())
        assertTrue(StudyToday.hasStudiedToday(emptyList(), listOf(done), now, zone))
    }

    @Test
    fun nothingTodayMeansNotStudied() {
        val old = progress(
            lastViewedAt = today.minusDays(2).atTime(9, 0).atZone(zone).toInstant(),
            completedAt = today.minusDays(2).atTime(9, 0).atZone(zone).toInstant(),
        )
        assertFalse(StudyToday.hasStudiedToday(emptyList(), listOf(old), now, zone))
    }
}
