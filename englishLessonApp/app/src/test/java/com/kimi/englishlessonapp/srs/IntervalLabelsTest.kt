package com.kimi.englishlessonapp.srs

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Table-driven coverage of every gradeable state × grade **under the scheduler's standalone
 * default** (`applySameDayFloor = true`): the resulting state and next-interval label.
 *
 * This is *not* the label a first-show learning card shows on a Review button — the session
 * withholds the same-day floor until the card's second show (SPEC "Review screen"), which is
 * asserted at the session layer in `ReviewSessionTest`. The
 * `firstShowKeepsTheStepLabelWhileSecondShowFloors` case pins the explicit flag behavior.
 */
class IntervalLabelsTest {
    private val zone = ZoneId.of("UTC")
    private val scheduler = Sm2Scheduler(zone)
    private val now = Instant.parse("2026-09-14T09:00:00Z")

    private fun state(
        state: LearningState,
        learningStep: Int = -1,
        intervalDays: Double = 0.0,
    ) = CardState(
        cardKey = "core/lsn1/recognition/w1",
        state = state,
        due = now,
        intervalDays = intervalDays,
        ease = 2.5,
        learningStep = learningStep,
        lastReviewedAt = now,
    )

    private data class Case(
        val label: String,
        val state: CardState,
        val grade: Grade,
        val expectedState: LearningState,
        val expectedLabel: String,
    )

    @Test
    fun everyGradeableStateGradePairHasTheSchedulerDefaultLabel() {
        val cases = listOf(
            Case("NEW/Again", state(LearningState.NEW), Grade.AGAIN, LearningState.LEARNING, "<1 min"),
            Case("NEW/Hard", state(LearningState.NEW), Grade.HARD, LearningState.LEARNING, "<10 min"),
            Case("NEW/Good", state(LearningState.NEW), Grade.GOOD, LearningState.LEARNING, "<10 min"),
            Case("NEW/Easy", state(LearningState.NEW), Grade.EASY, LearningState.REVIEW, "4 d"),

            Case("LEARNING0/Again", state(LearningState.LEARNING, 0), Grade.AGAIN, LearningState.LEARNING, "1 d"),
            Case("LEARNING0/Hard", state(LearningState.LEARNING, 0), Grade.HARD, LearningState.LEARNING, "1 d"),
            Case("LEARNING0/Good", state(LearningState.LEARNING, 0), Grade.GOOD, LearningState.LEARNING, "1 d"),
            Case("LEARNING0/Easy", state(LearningState.LEARNING, 0), Grade.EASY, LearningState.REVIEW, "4 d"),

            Case("LEARNING1/Again", state(LearningState.LEARNING, 1), Grade.AGAIN, LearningState.LEARNING, "1 d"),
            Case("LEARNING1/Hard", state(LearningState.LEARNING, 1), Grade.HARD, LearningState.LEARNING, "1 d"),
            Case("LEARNING1/Good", state(LearningState.LEARNING, 1), Grade.GOOD, LearningState.REVIEW, "1 d"),
            Case("LEARNING1/Easy", state(LearningState.LEARNING, 1), Grade.EASY, LearningState.REVIEW, "4 d"),

            Case(
                "REVIEW/Again",
                state(LearningState.REVIEW, -1, intervalDays = 10.0),
                Grade.AGAIN,
                LearningState.RELEARNING,
                "1 d",
            ),
            Case(
                "REVIEW/Hard",
                state(LearningState.REVIEW, -1, intervalDays = 10.0),
                Grade.HARD,
                LearningState.REVIEW,
                "12 d",
            ),
            Case(
                "REVIEW/Good",
                state(LearningState.REVIEW, -1, intervalDays = 10.0),
                Grade.GOOD,
                LearningState.REVIEW,
                "25 d",
            ),
            Case(
                "REVIEW/Easy",
                state(LearningState.REVIEW, -1, intervalDays = 10.0),
                Grade.EASY,
                LearningState.REVIEW,
                "33 d",
            ),

            Case(
                "RELEARNING/Again",
                state(LearningState.RELEARNING, 1, intervalDays = 10.0),
                Grade.AGAIN,
                LearningState.RELEARNING,
                "1 d",
            ),
            Case(
                "RELEARNING/Hard",
                state(LearningState.RELEARNING, 1, intervalDays = 10.0),
                Grade.HARD,
                LearningState.RELEARNING,
                "1 d",
            ),
            Case(
                "RELEARNING/Good",
                state(LearningState.RELEARNING, 1, intervalDays = 10.0),
                Grade.GOOD,
                LearningState.REVIEW,
                "10 d",
            ),
            Case(
                "RELEARNING/Easy",
                state(LearningState.RELEARNING, 1, intervalDays = 10.0),
                Grade.EASY,
                LearningState.REVIEW,
                "10 d",
            ),
        )

        cases.forEach { case ->
            val result = scheduler.grade(case.state, case.grade, now)
            assertEquals("${case.label} next state", case.expectedState, result.next.state)
            assertEquals("${case.label} label", case.expectedLabel, result.label)
        }
    }

    @Test
    fun firstShowKeepsTheStepLabelWhileSecondShowFloors() {
        val learningStepZero = state(LearningState.LEARNING, learningStep = 0)

        val firstShow = scheduler.grade(learningStepZero, Grade.GOOD, now, applySameDayFloor = false)
        assertEquals(now.plusSeconds(600), firstShow.next.due)
        assertEquals("<10 min", firstShow.label)

        val secondShow = scheduler.grade(learningStepZero, Grade.GOOD, now, applySameDayFloor = true)
        assertEquals(Instant.parse("2026-09-15T00:00:00Z"), secondShow.next.due)
        assertEquals("1 d", secondShow.label)
    }
}
