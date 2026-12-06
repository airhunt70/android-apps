package com.kimi.englishlessonapp.srs

import com.kimi.englishlessonapp.data.local.overlay.LessonProgress
import com.kimi.englishlessonapp.data.local.overlay.LessonStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewStatsTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.parse("2026-09-14")
    private val now = today.atTime(9, 0).atZone(zone).toInstant()

    private fun state(
        key: String,
        state: LearningState,
        intervalDays: Double = 0.0,
        due: Instant = now,
        lapses: Int = 0,
        orphaned: Boolean = false,
    ) = CardState(
        cardKey = key,
        state = state,
        orphaned = orphaned,
        due = due,
        intervalDays = intervalDays,
        lapses = lapses,
    )

    private fun log(key: String, date: LocalDate, grade: Grade = Grade.GOOD) = ReviewLog(
        cardKey = key,
        grade = grade,
        reviewedAt = date.atTime(12, 0).atZone(zone).toInstant(),
        priorIntervalDays = 0.0,
        nextIntervalDays = 0.0,
        ease = 2.5,
        elapsedDays = 0,
        scheduledDays = 0,
        stability = null,
        difficulty = null,
        isNewCard = false,
    )

    @Test
    fun wordsKnownCountsOnlyReviewCardsAtOrAboveTheThreshold() {
        val states = listOf(
            state("known", LearningState.REVIEW, intervalDays = 21.0),
            state("longer", LearningState.REVIEW, intervalDays = 40.0),
            state("young", LearningState.REVIEW, intervalDays = 20.0),
            state("learning", LearningState.LEARNING, intervalDays = 100.0),
        )

        assertEquals(2, ReviewStats.wordsKnown(states))
    }

    @Test
    fun suspendedAndOrphanedCardsAreNotWordsKnown() {
        val states = listOf(
            state("known", LearningState.REVIEW, intervalDays = 30.0),
            state("leech", LearningState.SUSPENDED, intervalDays = 30.0, lapses = 8),
            state("orphan", LearningState.REVIEW, intervalDays = 30.0, orphaned = true),
        )

        assertEquals(1, ReviewStats.wordsKnown(states))
    }

    @Test
    fun dueTodayIncludesDueAndNewButExcludesFutureAndSuspended() {
        val tomorrow = today.plusDays(2).atTime(9, 0).atZone(zone).toInstant()
        val states = listOf(
            state("due", LearningState.REVIEW, intervalDays = 5.0, due = now.minusSeconds(60)),
            state("new", LearningState.NEW, due = now),
            state("future", LearningState.REVIEW, intervalDays = 5.0, due = tomorrow),
            state("suspended", LearningState.SUSPENDED, due = now, lapses = 8),
        )

        assertEquals(2, ReviewStats.dueToday(states, now, zone))
    }

    @Test
    fun dueTodayCapsSynthesizedNewCardsByTheAllowance() {
        val states = listOf(
            state("new1", LearningState.NEW, due = now),
            state("new2", LearningState.NEW, due = now),
            state("new3", LearningState.NEW, due = now),
            state("due", LearningState.REVIEW, intervalDays = 5.0, due = now.minusSeconds(60)),
        )

        assertEquals(4, ReviewStats.dueToday(states, now, zone))
        assertEquals(3, ReviewStats.dueToday(states, now, zone, newAllowance = 2))
        assertEquals(1, ReviewStats.dueToday(states, now, zone, newAllowance = 0))
    }

    @Test
    fun weeklyQuestCountsDistinctStudyDaysInTheTrailingWindow() {
        val logs = listOf(
            log("a", today),
            log("b", today.minusDays(1)),
            log("c", today.minusDays(2)),
            log("d", today.minusDays(8)), // outside the 7-day window
        )

        val stats = ReviewStats.home(emptyList(), logs, now, zone)

        assertEquals(3, stats.questDaysStudied)
        assertEquals(5, stats.questTargetDays)
        assertEquals(7, stats.questWindowDays)
    }

    @Test
    fun streakCountsConsecutiveDaysEndingToday() {
        val logs = listOf(
            log("a", today),
            log("b", today.minusDays(1)),
            log("c", today.minusDays(2)),
            log("d", today.minusDays(4)), // gap at day 3
        )

        assertEquals(3, ReviewStats.home(emptyList(), logs, now, zone).streakDays)
    }

    @Test
    fun streakUsesYesterdayWhenTodayHasNoReview() {
        val logs = listOf(
            log("a", today.minusDays(1)),
            log("b", today.minusDays(2)),
        )

        assertEquals(2, ReviewStats.home(emptyList(), logs, now, zone).streakDays)
    }

    @Test
    fun minutesStudiedIsCarriedThroughAndNeverNegative() {
        assertEquals(7, ReviewStats.home(emptyList(), emptyList(), now, zone, minutesStudied = 7).minutesStudied)
        assertEquals(0, ReviewStats.home(emptyList(), emptyList(), now, zone, minutesStudied = -3).minutesStudied)
    }

    @Test
    fun needsRedesignListsOnlySuspendedLeeches() {
        val states = listOf(
            state("leech", LearningState.SUSPENDED, lapses = 8),
            state("orphan", LearningState.SUSPENDED, lapses = 0),
            state("active", LearningState.REVIEW, intervalDays = 10.0),
        )

        assertEquals(listOf("leech"), ReviewStats.needsRedesign(states).map { it.cardKey })
    }

    @Test
    fun aReadingOnlyDayCountsForTheWeeklyQuestAndStreak() {
        val viewed = LessonProgress(
            packId = "core",
            lessonKey = "lsn1",
            status = LessonStatus.IN_PROGRESS,
            completedAt = null,
            lastViewedAt = today.atTime(9, 0).atZone(zone).toInstant(),
        )

        val stats = ReviewStats.home(
            states = emptyList(),
            logs = emptyList(),
            now = now,
            zoneId = zone,
            lessonProgress = listOf(viewed),
        )

        assertEquals(1, stats.questDaysStudied)
        assertEquals(1, stats.streakDays)
    }

    @Test
    fun aCompletedLessonAlsoCountsAsAStudyDay() {
        val completed = LessonProgress(
            packId = "core",
            lessonKey = "lsn1",
            status = LessonStatus.DONE,
            completedAt = today.minusDays(1).atTime(18, 0).atZone(zone).toInstant(),
            lastViewedAt = null,
        )

        val stats = ReviewStats.home(
            states = emptyList(),
            logs = emptyList(),
            now = now,
            zoneId = zone,
            lessonProgress = listOf(completed),
        )

        assertEquals(1, stats.questDaysStudied)
        assertEquals(1, stats.streakDays)
    }
}
