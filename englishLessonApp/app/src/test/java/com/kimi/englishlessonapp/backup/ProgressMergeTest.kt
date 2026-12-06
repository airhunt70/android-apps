package com.kimi.englishlessonapp.backup

import com.kimi.englishlessonapp.data.local.overlay.LessonNote
import com.kimi.englishlessonapp.data.local.overlay.LessonProgress
import com.kimi.englishlessonapp.data.local.overlay.LessonStatus
import com.kimi.englishlessonapp.srs.CardState
import com.kimi.englishlessonapp.srs.Grade
import com.kimi.englishlessonapp.srs.LearningState
import com.kimi.englishlessonapp.srs.ReviewLog
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressMergeTest {
    private val older = Instant.parse("2026-09-01T00:00:00Z")
    private val newer = Instant.parse("2026-09-10T00:00:00Z")

    private fun state(cardKey: String, lastReviewedAt: Instant?, orphaned: Boolean = false) = CardState(
        cardKey = cardKey,
        state = if (orphaned) LearningState.SUSPENDED else LearningState.REVIEW,
        orphaned = orphaned,
        due = newer,
        lastReviewedAt = lastReviewedAt,
    )

    private fun log(id: Long, cardKey: String, at: Instant, grade: Grade = Grade.GOOD) = ReviewLog(
        id = id,
        cardKey = cardKey,
        grade = grade,
        reviewedAt = at,
        priorIntervalDays = 1.0,
        nextIntervalDays = 2.0,
        ease = 2.5,
        elapsedDays = 1,
        scheduledDays = 2,
        stability = null,
        difficulty = null,
        isNewCard = false,
    )

    @Test
    fun cardStateWithNewerLastReviewWins() {
        val existing = state("a", newer)
        val incoming = state("a", older)

        assertTrue(ProgressMerge.cardStatesToUpsert(listOf(existing), listOf(incoming)).isEmpty())

        val winner = ProgressMerge.cardStatesToUpsert(listOf(state("a", older)), listOf(state("a", newer)))
        assertEquals(listOf(newer), winner.map { it.lastReviewedAt })
    }

    @Test
    fun aNewerOrphanStaysOrphanedOnMerge() {
        val live = state("a", older)
        val orphan = state("a", newer, orphaned = true)

        val result = ProgressMerge.cardStatesToUpsert(listOf(live), listOf(orphan))

        assertEquals(1, result.size)
        assertTrue(result.single().orphaned)
        assertEquals(LearningState.SUSPENDED, result.single().state)
    }

    @Test
    fun anOlderOrphanDoesNotOverwriteALiveCard() {
        val live = state("a", newer)
        val orphan = state("a", older, orphaned = true)

        assertTrue(ProgressMerge.cardStatesToUpsert(listOf(live), listOf(orphan)).isEmpty())
    }

    @Test
    fun reviewLogsAreDeduplicatedOnCardKeyTimestampAndGrade() {
        val existing = listOf(log(1, "a", older), log(2, "a", newer))
        val incoming = listOf(
            log(3, "a", older),
            log(4, "a", newer, Grade.EASY),
            log(5, "b", newer),
            log(6, "b", newer),
        )

        val toInsert = ProgressMerge.reviewLogsToInsert(existing, incoming)

        assertEquals(2, toInsert.size)
        assertTrue(toInsert.all { it.id == 0L })
        assertEquals(
            setOf(Triple("a", newer, Grade.EASY), Triple("b", newer, Grade.GOOD)),
            toInsert.map { Triple(it.cardKey, it.reviewedAt, it.grade) }.toSet(),
        )
    }

    @Test
    fun progressWithNewerTimestampWins() {
        val existing = LessonProgress("p", "l", LessonStatus.IN_PROGRESS, null, older)
        val incoming = LessonProgress("p", "l", LessonStatus.DONE, newer, newer)

        val result = ProgressMerge.progressToUpsert(listOf(existing), listOf(incoming))

        assertEquals(listOf(incoming), result)
        assertTrue(ProgressMerge.progressToUpsert(listOf(incoming), listOf(existing)).isEmpty())
    }

    @Test
    fun aNewerIncomingViewDoesNotDowngradeALocalCompletion() {
        val local = LessonProgress(
            packId = "p",
            lessonKey = "l",
            status = LessonStatus.DONE,
            completedAt = newer,
            lastViewedAt = newer,
        )
        val incoming = LessonProgress(
            packId = "p",
            lessonKey = "l",
            status = LessonStatus.IN_PROGRESS,
            completedAt = older,
            lastViewedAt = newer.plusSeconds(86_400),
        )

        val result = ProgressMerge.progressToUpsert(listOf(local), listOf(incoming))

        val merged = result.single()
        assertEquals(LessonStatus.DONE, merged.status)
        assertEquals(newer, merged.completedAt)
        assertEquals(newer.plusSeconds(86_400), merged.lastViewedAt)
    }

    @Test
    fun aLesserIncomingProgressRowIsNotRewritten() {
        val local = LessonProgress("p", "l", LessonStatus.IN_PROGRESS, null, newer)
        val incoming = LessonProgress("p", "l", LessonStatus.NOT_STARTED, null, older)

        assertTrue(ProgressMerge.progressToUpsert(listOf(local), listOf(incoming)).isEmpty())
    }

    @Test
    fun progressMergeCombinesACompletedAndANewerViewedAcrossRecords() {
        val local = LessonProgress("p", "l", LessonStatus.IN_PROGRESS, null, older)
        val incoming = LessonProgress("p", "l", LessonStatus.DONE, newer, newer.plusSeconds(60))

        val merged = ProgressMerge.progressToUpsert(listOf(local), listOf(incoming)).single()

        assertEquals(LessonStatus.DONE, merged.status)
        assertEquals(newer, merged.completedAt)
        assertEquals(newer.plusSeconds(60), merged.lastViewedAt)
    }

    @Test
    fun anIdenticalIncomingProgressRowIsNotRewritten() {
        val local = LessonProgress("p", "l", LessonStatus.IN_PROGRESS, null, newer)
        val incoming = LessonProgress("p", "l", LessonStatus.IN_PROGRESS, null, newer)

        assertTrue(ProgressMerge.progressToUpsert(listOf(local), listOf(incoming)).isEmpty())
    }

    @Test
    fun anExactCardStateTimestampTieLetsTheIncomingRecordWin() {
        val existing = state("a", newer)
        val incoming = state("a", newer).copy(intervalDays = 42.0)

        val result = ProgressMerge.cardStatesToUpsert(listOf(existing), listOf(incoming))

        assertEquals(1, result.size)
        assertEquals(42.0, result.single().intervalDays, 1e-9)
    }

    @Test
    fun anExactNoteTimestampTieLetsTheIncomingRecordWin() {
        val existing = LessonNote("p", "l", "old", newer)
        val incoming = LessonNote("p", "l", "new", newer)

        assertEquals(listOf(incoming), ProgressMerge.notesToUpsert(listOf(existing), listOf(incoming)))
    }

    @Test
    fun noteWithNewerUpdatedAtWins() {
        val existing = LessonNote("p", "l", "old", older)
        val incoming = LessonNote("p", "l", "new", newer)

        assertEquals(listOf(incoming), ProgressMerge.notesToUpsert(listOf(existing), listOf(incoming)))
        assertTrue(ProgressMerge.notesToUpsert(listOf(incoming), listOf(existing)).isEmpty())
    }

    @Test
    fun recordsForBrandNewKeysAreAlwaysWritten() {
        assertTrue(ProgressMerge.cardStatesToUpsert(emptyList(), listOf(state("a", null))).isNotEmpty())
        assertFalse(ProgressMerge.reviewLogsToInsert(emptyList(), listOf(log(0, "a", older))).isEmpty())
    }
}
