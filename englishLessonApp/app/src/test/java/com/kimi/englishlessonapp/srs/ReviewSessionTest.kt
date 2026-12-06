package com.kimi.englishlessonapp.srs

import com.kimi.englishlessonapp.content.CardType
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewSessionTest {
    private val zone = ZoneId.of("UTC")
    private val scheduler = Sm2Scheduler(zone)
    private val now = Instant.parse("2026-09-14T09:00:00Z")
    private val nextDayStart = Instant.parse("2026-09-15T00:00:00Z")

    private fun card(stableId: String = "w1", type: CardType = CardType.RECOGNITION) = ReviewCard(
        cardKey = "core/lsn1/${type.key}/$stableId",
        packId = "core",
        lessonKey = "lsn1",
        type = type,
        prompt = "słowo",
        answer = "word",
        audioText = "słowo",
        stableId = stableId,
    )

    private fun session(cards: List<ReviewCard> = listOf(card())): ReviewSession {
        val items = cards.map { QueueItem(it, scheduler.newCard(it.cardKey, now), QueueKind.NEW) }
        return ReviewSession(items, scheduler)
    }

    private fun ReviewSession.gradeApplied(grade: Grade, at: Instant = now): GradeOutcome {
        val result = grade(grade, at)
        assertTrue("expected applied but was $result", result is GradeResult.Applied)
        return (result as GradeResult.Applied).outcome
    }

    @Test
    fun newAgainThenGoodFloorsToNextLocalDay() {
        val session = session()

        val first = session.gradeApplied(Grade.AGAIN)
        assertEquals(LearningState.LEARNING, first.next.state)
        assertEquals(now.plusSeconds(60), first.next.due) // first show keeps the in-session step
        assertTrue(session.remaining == 1) // re-inserted for the second show

        val second = session.gradeApplied(Grade.GOOD)
        assertEquals(LearningState.LEARNING, second.next.state)
        assertEquals(1, second.next.learningStep)
        assertEquals(nextDayStart, second.next.due) // second show floored
        assertEquals("1 d", second.label)
        assertTrue(session.isEmpty)
    }

    @Test
    fun firstShowLearningStepIsNotFloored() {
        val session = session()
        val outcome = session.gradeApplied(Grade.GOOD)
        assertEquals(now.plusSeconds(600), outcome.next.due)
        assertEquals("<10 min", outcome.label)
    }

    @Test
    fun cardIsShownAtMostTwicePerSession() {
        val session = session()
        session.gradeApplied(Grade.AGAIN) // shown once, re-inserted
        assertEquals(1, session.remaining)
        session.gradeApplied(Grade.HARD) // second show -> must not be re-inserted
        assertTrue(session.isEmpty)
    }

    @Test
    fun graduatingCardIsNotReinserted() {
        val session = session()
        session.gradeApplied(Grade.EASY)
        assertTrue(session.isEmpty)
    }

    @Test
    fun undoRestoresThePriorStateAndCard() {
        val session = session()
        session.gradeApplied(Grade.GOOD)
        assertTrue(session.canUndo)

        val undone = session.undo()

        assertEquals(card().cardKey, undone!!.card.cardKey)
        assertEquals(LearningState.NEW, undone.priorState.state)
        assertEquals(now, session.current()!!.state.due)
        assertEquals(LearningState.NEW, session.current()!!.state.state)
        assertFalse(session.canUndo)
    }

    @Test
    fun undoRemovesTheReinsertedSecondShow() {
        val session = session()
        session.gradeApplied(Grade.AGAIN)
        assertEquals(1, session.remaining)
        assertEquals(LearningState.LEARNING, session.current()!!.state.state)

        session.undo()

        // The re-inserted copy is gone and the original NEW card is back in the queue exactly once.
        assertEquals(1, session.remaining)
        assertEquals(LearningState.NEW, session.current()!!.state.state)
    }

    @Test
    fun previewMatchesTheGradedResult() {
        val session = session()
        val preview = session.preview(Grade.EASY, now)!!
        val graded = session.gradeApplied(Grade.EASY)
        assertEquals(preview.next.state, graded.next.state)
        assertEquals(preview.label, graded.label)
    }

    @Test
    fun secondShowPreviewFloorsAndMatchesTheGrade() {
        val leftover = QueueItem(
            card(),
            scheduler.newCard(card().cardKey, now).copy(
                state = LearningState.LEARNING,
                learningStep = 0,
                due = now,
            ),
            QueueKind.LEARNING,
        )
        val session = ReviewSession(listOf(leftover), scheduler)

        val first = session.preview(Grade.GOOD, now)!!
        assertEquals("<10 min", first.label) // first show keeps the step, not a floored "1 d"
        assertEquals(now.plusSeconds(600), first.next.due)

        session.gradeApplied(Grade.GOOD) // re-inserts for the second show

        val second = session.preview(Grade.AGAIN, now)!!
        assertEquals("1 d", second.label)
        assertEquals(nextDayStart, second.next.due)
    }

    @Test
    fun duplicateGradeOfTheDisplayedCardIsRejectedAndDoesNotAdvance() {
        val first = card("a")
        val second = card("b")
        val session = session(listOf(first, second))

        val applied = session.grade(Grade.EASY, now, expectedCardKey = first.cardKey)
        assertTrue(applied is GradeResult.Applied)
        assertEquals(second.cardKey, session.current()!!.card.cardKey)

        // The same tap arrives again for the old card: it must not grade the next card.
        val duplicate = session.grade(Grade.GOOD, now, expectedCardKey = first.cardKey)
        assertTrue(duplicate is GradeResult.StaleCard)
        assertEquals(second.cardKey, session.current()!!.card.cardKey)
        assertTrue(session.remaining == 1)
    }

    @Test
    fun gradeOnAnEmptySessionReturnsEmptyQueueInsteadOfThrowing() {
        val session = session()
        session.gradeApplied(Grade.EASY)
        assertTrue(session.isEmpty)

        val result = session.grade(Grade.GOOD, now)

        assertEquals(GradeResult.EmptyQueue, result)
    }

    @Test
    fun attachLogIdIsCarriedIntoUndo() {
        val session = session()
        session.grade(Grade.GOOD, now)
        session.attachLogId(42L)

        assertEquals(42L, session.undo()!!.logId)
    }
}
