package com.kimi.englishlessonapp.srs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

class Sm2SchedulerTest {
    private val zone = ZoneId.of("UTC")
    private val scheduler = Sm2Scheduler(zone)
    private val now = Instant.parse("2026-09-14T09:00:00Z")
    private val nextDayStart = Instant.parse("2026-09-15T00:00:00Z")

    private fun newState() = scheduler.newCard("core/lsn1/recognition/x", now)

    private fun reviewState(
        interval: Double,
        ease: Double = 2.5,
        lapses: Int = 0,
        lastReviewedAt: Instant? = now.minus(interval.toLong(), ChronoUnit.DAYS),
    ) = CardState(
        cardKey = "core/lsn1/recognition/x",
        state = LearningState.REVIEW,
        due = now,
        intervalDays = interval,
        ease = ease,
        lapses = lapses,
        reps = 5,
        learningStep = -1,
        lastReviewedAt = lastReviewedAt,
    )

    @Test
    fun initialCardIsNew() {
        val state = scheduler.initial(now)
        assertEquals(LearningState.NEW, state.state)
        assertEquals(2.50, state.ease, 1e-9)
        assertEquals(0.0, state.intervalDays, 1e-9)
        assertEquals(-1, state.learningStep)
        assertEquals(now, state.due)
    }

    @Test
    fun newAgainEntersLearningAtStepZero() {
        val result = scheduler.grade(newState(), Grade.AGAIN, now)
        assertEquals(LearningState.LEARNING, result.next.state)
        assertEquals(0, result.next.learningStep)
        assertEquals(now.plusSeconds(60), result.next.due)
        assertEquals("<1 min", result.label)
        assertEquals(1, result.next.reps)
        assertTrue(result.reviewLog.isNewCard)
        assertEquals(0.0, result.reviewLog.priorIntervalDays, 1e-9)
        assertEquals(2.50, result.next.ease, 1e-9)
    }

    @Test
    fun newHardEntersStepOneWithoutEaseChange() {
        val result = scheduler.grade(newState(), Grade.HARD, now)
        assertEquals(LearningState.LEARNING, result.next.state)
        assertEquals(1, result.next.learningStep)
        assertEquals(now.plusSeconds(600), result.next.due)
        assertEquals("<10 min", result.label)
        assertEquals(2.50, result.next.ease, 1e-9)
    }

    @Test
    fun newGoodEntersStepOne() {
        val result = scheduler.grade(newState(), Grade.GOOD, now)
        assertEquals(LearningState.LEARNING, result.next.state)
        assertEquals(1, result.next.learningStep)
        assertEquals(now.plusSeconds(600), result.next.due)
        assertEquals("<10 min", result.label)
    }

    @Test
    fun firstShowLearningStepIsNotFloored() {
        val result = scheduler.grade(newState(), Grade.GOOD, now)
        assertEquals(now.plusSeconds(600), result.next.due)
    }

    @Test
    fun newEasyGraduatesToReviewAtFourDays() {
        val result = scheduler.grade(newState(), Grade.EASY, now)
        assertEquals(LearningState.REVIEW, result.next.state)
        assertEquals(4.0, result.next.intervalDays, 1e-9)
        assertEquals(now.plus(4, ChronoUnit.DAYS), result.next.due)
        assertEquals("4 d", result.label)
        assertEquals(-1, result.next.learningStep)
    }

    @Test
    fun secondShowGoodAdvancesButFloorsToNextDay() {
        val learning = scheduler.grade(newState(), Grade.AGAIN, now).next
        val result = scheduler.grade(learning, Grade.GOOD, now)
        assertEquals(LearningState.LEARNING, result.next.state)
        assertEquals(1, result.next.learningStep)
        assertEquals(nextDayStart, result.next.due)
        assertEquals("1 d", result.label)
    }

    @Test
    fun secondShowHardRepeatsStepAndFloors() {
        val learning = scheduler.grade(newState(), Grade.AGAIN, now).next
        val result = scheduler.grade(learning, Grade.HARD, now)
        assertEquals(LearningState.LEARNING, result.next.state)
        assertEquals(0, result.next.learningStep)
        assertEquals(nextDayStart, result.next.due)
        assertEquals("1 d", result.label)
        assertEquals(2.50, result.next.ease, 1e-9)
    }

    @Test
    fun learningEasyGraduatesAtFourDays() {
        val learning = scheduler.grade(newState(), Grade.AGAIN, now).next
        val result = scheduler.grade(learning, Grade.EASY, now)
        assertEquals(LearningState.REVIEW, result.next.state)
        assertEquals(4.0, result.next.intervalDays, 1e-9)
    }

    @Test
    fun goodAtLastLearningStepGraduatesAtOneDay() {
        val learning = scheduler.grade(newState(), Grade.GOOD, now).next
        val result = scheduler.grade(learning, Grade.GOOD, now)
        assertEquals(LearningState.REVIEW, result.next.state)
        assertEquals(1.0, result.next.intervalDays, 1e-9)
        assertEquals(now.plus(1, ChronoUnit.DAYS), result.next.due)
        assertEquals("1 d", result.label)
    }

    @Test
    fun reviewAgainEntersRelearningAtReducedInterval() {
        val result = scheduler.grade(reviewState(interval = 10.0), Grade.AGAIN, now, applySameDayFloor = false)
        assertEquals(LearningState.RELEARNING, result.next.state)
        assertEquals(2.0, result.next.intervalDays, 1e-9)
        assertEquals(2.30, result.next.ease, 1e-9)
        assertEquals(1, result.next.learningStep)
        assertEquals(1, result.next.lapses)
        assertEquals(now.plus(10, ChronoUnit.MINUTES), result.next.due)
        assertEquals("<10 min", result.label)
    }

    @Test
    fun reviewIntervalAddsCalendarDaysAcrossDst() {
        val warsaw = Sm2Scheduler(ZoneId.of("Europe/Warsaw"))
        // 2026-03-29 is the EU spring-forward (UTC+1 -> UTC+2). A due one calendar day later at the
        // same wall clock is 21:30Z, not 22:30Z (which a fixed 24h addition would produce).
        val instant = Instant.parse("2026-03-28T22:30:00Z")
        val state = CardState(
            cardKey = "core/lsn1/recognition/x",
            state = LearningState.REVIEW,
            due = instant,
            intervalDays = 1.0,
            ease = 1.30,
            reps = 5,
            learningStep = -1,
            lastReviewedAt = instant.minus(1, ChronoUnit.DAYS),
        )

        val result = warsaw.grade(state, Grade.GOOD, instant, applySameDayFloor = false)

        assertEquals(Instant.parse("2026-03-29T21:30:00Z"), result.next.due)
    }

    @Test
    fun relearningGoodExitsAtTheStoredReducedInterval() {
        val relearning = scheduler.grade(reviewState(interval = 10.0), Grade.AGAIN, now).next
        val result = scheduler.grade(relearning, Grade.GOOD, now)
        assertEquals(LearningState.REVIEW, result.next.state)
        assertEquals(2.0, result.next.intervalDays, 1e-9)
        assertEquals(now.plus(2, ChronoUnit.DAYS), result.next.due)
        assertEquals(-1, result.next.learningStep)
    }

    @Test
    fun relearningEasyExitsAtTheStoredReducedInterval() {
        val relearning = scheduler.grade(reviewState(interval = 10.0), Grade.AGAIN, now).next
        val result = scheduler.grade(relearning, Grade.EASY, now)
        assertEquals(LearningState.REVIEW, result.next.state)
        assertEquals(2.0, result.next.intervalDays, 1e-9)
    }

    @Test
    fun relearningAgainResetsStepAndFloors() {
        val relearning = scheduler.grade(reviewState(interval = 10.0), Grade.AGAIN, now).next
        val result = scheduler.grade(relearning, Grade.AGAIN, now)
        assertEquals(LearningState.RELEARNING, result.next.state)
        assertEquals(0, result.next.learningStep)
        assertEquals(nextDayStart, result.next.due)
    }

    @Test
    fun relearningAgainKeepsTheReducedIntervalForAGoodExit() {
        val relearning = scheduler.grade(reviewState(interval = 100.0), Grade.AGAIN, now).next
        assertEquals(20.0, relearning.intervalDays, 1e-9)
        val afterAgain = scheduler.grade(relearning, Grade.AGAIN, now).next
        assertEquals(LearningState.RELEARNING, afterAgain.state)
        assertEquals(20.0, afterAgain.intervalDays, 1e-9)
        val result = scheduler.grade(afterAgain, Grade.GOOD, now)
        assertEquals(LearningState.REVIEW, result.next.state)
        assertEquals(20.0, result.next.intervalDays, 1e-9)
        assertEquals(now.plus(20, ChronoUnit.DAYS), result.next.due)
    }

    @Test
    fun relearningHardKeepsTheReducedIntervalForAnEasyExit() {
        val relearning = scheduler.grade(reviewState(interval = 100.0), Grade.AGAIN, now).next
        assertEquals(20.0, relearning.intervalDays, 1e-9)
        val afterHard = scheduler.grade(relearning, Grade.HARD, now).next
        assertEquals(LearningState.RELEARNING, afterHard.state)
        assertEquals(20.0, afterHard.intervalDays, 1e-9)
        val result = scheduler.grade(afterHard, Grade.EASY, now)
        assertEquals(LearningState.REVIEW, result.next.state)
        assertEquals(20.0, result.next.intervalDays, 1e-9)
        assertEquals(now.plus(20, ChronoUnit.DAYS), result.next.due)
    }

    @Test
    fun reviewHardUsesHardMultiplierAndPenalty() {
        val result = scheduler.grade(reviewState(interval = 10.0), Grade.HARD, now)
        assertEquals(12.0, result.next.intervalDays, 1e-9)
        assertEquals(2.35, result.next.ease, 1e-9)
        assertEquals(now.plus(12, ChronoUnit.DAYS), result.next.due)
    }

    @Test
    fun reviewGoodMultipliesByEaseAndKeepsEase() {
        val result = scheduler.grade(reviewState(interval = 10.0), Grade.GOOD, now)
        assertEquals(25.0, result.next.intervalDays, 1e-9)
        assertEquals(2.50, result.next.ease, 1e-9)
    }

    @Test
    fun reviewEasyAppliesBonusAndEaseIncrease() {
        val result = scheduler.grade(reviewState(interval = 10.0), Grade.EASY, now)
        assertEquals(33.0, result.next.intervalDays, 1e-9)
        assertEquals(2.65, result.next.ease, 1e-9)
    }

    @Test
    fun reviewAgainIncrementsLapses() {
        val result = scheduler.grade(reviewState(interval = 10.0, lapses = 3), Grade.AGAIN, now)
        assertEquals(4, result.next.lapses)
    }

    @Test
    fun eighthLapseSuspendsAsLeech() {
        val result = scheduler.grade(reviewState(interval = 10.0, lapses = 7), Grade.AGAIN, now)
        assertEquals(LearningState.SUSPENDED, result.next.state)
        assertEquals(LearningState.RELEARNING, result.next.priorState)
        assertEquals(8, result.next.lapses)
    }

    @Test
    fun intervalIsClampedToMaximum() {
        val result = scheduler.grade(reviewState(interval = 730.0, ease = 2.8), Grade.GOOD, now)
        assertEquals(730.0, result.next.intervalDays, 1e-9)
    }

    @Test
    fun easeIsClampedToMinimum() {
        val result = scheduler.grade(reviewState(interval = 10.0, ease = 1.30), Grade.HARD, now)
        assertEquals(1.30, result.next.ease, 1e-9)
    }

    @Test
    fun easeIsClampedToMaximum() {
        val result = scheduler.grade(reviewState(interval = 10.0, ease = 2.80), Grade.EASY, now)
        assertEquals(2.80, result.next.ease, 1e-9)
    }

    @Test(expected = IllegalArgumentException::class)
    fun suspendedCardsAreNotGradeable() {
        val suspended = reviewState(interval = 10.0).copy(state = LearningState.SUSPENDED)
        scheduler.grade(suspended, Grade.GOOD, now)
    }

    @Test
    fun unsuspendRestoresThePriorState() {
        val suspended = reviewState(interval = 10.0).copy(
            state = LearningState.SUSPENDED,
            priorState = LearningState.REVIEW,
        )
        val restored = scheduler.unsuspend(suspended)
        assertEquals(LearningState.REVIEW, restored.state)
        assertNull(restored.priorState)
        assertEquals(10.0, restored.intervalDays, 1e-9)
    }

    @Test
    fun unsuspendFallsBackToReviewWhenPriorStateIsNull() {
        val suspended = CardState(cardKey = "k", state = LearningState.SUSPENDED, due = now)
        assertEquals(LearningState.REVIEW, scheduler.unsuspend(suspended).state)
    }

    @Test
    fun tracksElapsedAndScheduledDays() {
        val state = reviewState(interval = 10.0, lastReviewedAt = now.minus(3, ChronoUnit.DAYS))
        val result = scheduler.grade(state, Grade.GOOD, now)
        assertEquals(3, result.reviewLog.elapsedDays)
        assertEquals(10, result.reviewLog.scheduledDays)
        assertTrue(!result.reviewLog.isNewCard)
    }

    @Test
    fun sameDayFloorUsesInjectedZone() {
        val tokyo = Sm2Scheduler(ZoneId.of("Asia/Tokyo"))
        val localNow = Instant.parse("2026-09-14T14:00:00Z") // 23:00 in Tokyo
        val learning = tokyo.grade(tokyo.newCard("k", localNow), Grade.AGAIN, localNow).next
        val result = tokyo.grade(learning, Grade.AGAIN, localNow)
        val expected = Instant.parse("2026-09-14T15:00:00Z") // next local midnight in Tokyo
        assertEquals(expected, result.next.due)
    }
}
