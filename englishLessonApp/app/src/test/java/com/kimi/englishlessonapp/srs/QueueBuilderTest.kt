package com.kimi.englishlessonapp.srs

import com.kimi.englishlessonapp.content.CardType
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueBuilderTest {
    private val zone = ZoneId.of("UTC")
    private val builder = QueueBuilder(zone)
    private val now = Instant.parse("2026-09-14T09:00:00Z")

    private fun card(
        id: String,
        type: CardType = CardType.RECOGNITION,
        stableId: String = id,
        ordinal: Int = 0,
    ) = ReviewCard(
        cardKey = "core/lsn1/${type.key}/$stableId",
        packId = "core",
        lessonKey = "lsn1",
        type = type,
        prompt = "prompt $id",
        answer = "answer $id",
        audioText = null,
        stableId = stableId,
        ordinal = ordinal,
    )

    private fun state(
        card: ReviewCard,
        state: LearningState,
        due: Instant = now,
        lapses: Int = 0,
        learningStep: Int = -1,
        orphaned: Boolean = false,
        intervalDays: Double = 0.0,
        priorState: LearningState? = null,
    ) = CardState(
        cardKey = card.cardKey,
        state = state,
        priorState = priorState,
        orphaned = orphaned,
        due = due,
        intervalDays = intervalDays,
        lapses = lapses,
        learningStep = learningStep,
    )

    private fun log(cardKey: String, at: Instant, isNew: Boolean, grade: Grade = Grade.GOOD) = ReviewLog(
        cardKey = cardKey,
        grade = grade,
        reviewedAt = at,
        priorIntervalDays = 0.0,
        nextIntervalDays = 0.0,
        ease = 2.5,
        elapsedDays = 0,
        scheduledDays = 0,
        stability = null,
        difficulty = null,
        isNewCard = isNew,
    )

    @Test
    fun newCardsAreCappedByTheDailyAllowance() {
        val cards = (1..5).map { card("n$it", ordinal = it) }
        val states = cards.associate { it.cardKey to state(it, LearningState.NEW) }

        val queue = builder.build(now, cards, states, newCapPerDay = 2)

        assertEquals(2, queue.size)
        assertEquals(listOf("n1", "n2"), queue.items.map { it.card.stableId })
    }

    @Test
    fun newCapIsCountedByFirstReviewLocalDate() {
        val cards = (1..3).map { card("n$it", ordinal = it) }
        val states = cards.associate { it.cardKey to state(it, LearningState.NEW) }
        val logs = listOf(
            log(cards[0].cardKey, now.minusSeconds(3600), isNew = true),
            log(cards[1].cardKey, now.minusSeconds(3 * 86_400), isNew = true),
        )

        val queue = builder.build(now, cards, states, logs, newCapPerDay = 2)

        // One first-review today -> only one new card remains under a cap of 2.
        assertEquals(1, queue.size)
        assertEquals(1, queue.newIntroducedToday)
    }

    @Test
    fun reviewCardsAreCappedByTheDailyAllowance() {
        val cards = (1..5).map { card("r$it", type = CardType.RECOGNITION, stableId = "r$it", ordinal = it) }
        val states = cards.associate {
            it.cardKey to state(it, LearningState.REVIEW, due = now.minusSeconds(600), intervalDays = 30.0)
        }
        val logs = (1..3).map { log(cards[0].cardKey, now.minusSeconds(7200), isNew = false) }

        val queue = builder.build(now, cards, states, logs, reviewCapPerDay = 4)

        // 4 reviews/day cap with 3 already done -> 1 due review enqueued.
        assertEquals(1, queue.size)
        assertEquals(3, queue.reviewsDoneToday)
    }

    @Test
    fun learningCardsAreAlwaysIncludedAndUncapped() {
        val cards = (1..30).map { card("l$it", ordinal = it) }
        val states = cards.associate {
            it.cardKey to state(it, LearningState.LEARNING, due = now.minusSeconds(60), learningStep = 0)
        }

        val queue = builder.build(now, cards, states, newCapPerDay = 0, reviewCapPerDay = 0)

        assertEquals(30, queue.size)
        assertTrue(queue.items.all { it.kind == QueueKind.LEARNING })
    }

    @Test
    fun productionIsStagedUntilRecognitionPassesTheFirstStep() {
        val recognition = card("w1")
        val production = card("w1", CardType.PRODUCTION, stableId = "w1", ordinal = 1)

        fun queueWith(recogState: LearningState, step: Int) = builder.build(
            now,
            listOf(recognition, production),
            mapOf(recognition.cardKey to state(recognition, recogState, learningStep = step)),
            newCapPerDay = 10,
        )

        assertEquals(1, queueWith(LearningState.NEW, -1).size) // recognition only
        assertEquals(1, queueWith(LearningState.LEARNING, 0).size) // still first step
        assertEquals(2, queueWith(LearningState.LEARNING, 1).size) // past first step
        assertEquals(2, queueWith(LearningState.REVIEW, -1).size)
    }

    @Test
    fun suspendedCardsAndSuspendedLeechesAreExcluded() {
        val suspended = card("s1")
        val leech = card("s2")
        val cards = listOf(suspended, leech)
        val states = mapOf(
            suspended.cardKey to state(suspended, LearningState.SUSPENDED),
            leech.cardKey to state(
                leech,
                LearningState.SUSPENDED,
                lapses = SrsConstants.LEECH_LAPSES,
                priorState = LearningState.RELEARNING,
            ),
        )

        val queue = builder.build(now, cards, states)

        assertTrue(queue.items.isEmpty())
    }

    @Test
    fun anUnsuspendedLeechReturnsToTheQueue() {
        val leechCard = card("leech")
        val suspended = state(
            leechCard,
            LearningState.SUSPENDED,
            lapses = SrsConstants.LEECH_LAPSES,
            priorState = LearningState.RELEARNING,
            learningStep = 1,
        )
        val restored = Sm2Scheduler(zone).unsuspend(suspended)
        assertEquals(LearningState.RELEARNING, restored.state)

        val queue = builder.build(now, listOf(leechCard), mapOf(leechCard.cardKey to restored))

        assertEquals(1, queue.size)
        assertEquals(leechCard.cardKey, queue.items.single().card.cardKey)
        assertTrue(builder.strandedProduction(listOf(leechCard), mapOf(leechCard.cardKey to restored)).isEmpty())
    }

    @Test
    fun aLearningCardDueNextDayIsNotEnqueuedSameDay() {
        val learning = card("l1")
        val states = mapOf(
            learning.cardKey to state(
                learning,
                LearningState.LEARNING,
                due = Instant.parse("2026-09-15T00:00:00Z"),
                learningStep = 0,
            ),
        )

        val queue = builder.build(now, listOf(learning), states)

        assertTrue(queue.items.isEmpty())
    }

    @Test
    fun aLearningCardDueNowIsEnqueued() {
        val learning = card("l1")
        val states = mapOf(
            learning.cardKey to state(learning, LearningState.LEARNING, due = now, learningStep = 0),
        )

        val queue = builder.build(now, listOf(learning), states)

        assertEquals(1, queue.size)
    }

    @Test
    fun productionWithAbsentRecognitionIsReportedAsStranded() {
        val production = card("w1", CardType.PRODUCTION, stableId = "w1", ordinal = 1)

        val queue = builder.build(now, listOf(production), emptyMap())

        assertTrue(queue.items.isEmpty())
        assertEquals(listOf(production.cardKey), queue.strandedProduction.map { it.cardKey })
    }

    @Test
    fun productionWithUnintroducedRecognitionStaysStagedWithoutBeingStranded() {
        val recognition = card("w1")
        val production = card("w1", CardType.PRODUCTION, stableId = "w1", ordinal = 1)
        val states = mapOf(
            recognition.cardKey to state(recognition, LearningState.NEW),
            production.cardKey to state(production, LearningState.NEW),
        )

        val queue = builder.build(now, listOf(recognition, production), states)

        assertEquals(1, queue.size)
        assertTrue(queue.strandedProduction.isEmpty())
    }

    @Test
    fun productionWithSuspendedRecognitionIsReportedAsStranded() {
        val recognition = card("w1")
        val production = card("w1", CardType.PRODUCTION, stableId = "w1", ordinal = 1)
        val states = mapOf(
            recognition.cardKey to state(
                recognition,
                LearningState.SUSPENDED,
                priorState = LearningState.REVIEW,
            ),
            production.cardKey to state(production, LearningState.NEW),
        )

        val queue = builder.build(now, listOf(recognition, production), states)

        assertTrue(queue.items.isEmpty())
        assertEquals(listOf(production.cardKey), queue.strandedProduction.map { it.cardKey })
    }

    @Test
    fun productionWithOrphanedRecognitionIsReportedAsStranded() {
        val recognition = card("w1")
        val production = card("w1", CardType.PRODUCTION, stableId = "w1", ordinal = 1)
        val states = mapOf(
            recognition.cardKey to state(
                recognition,
                LearningState.REVIEW,
                orphaned = true,
                intervalDays = 10.0,
            ),
            production.cardKey to state(production, LearningState.NEW),
        )

        val queue = builder.build(now, listOf(recognition, production), states)

        assertTrue(queue.items.isEmpty())
        assertEquals(listOf(production.cardKey), queue.strandedProduction.map { it.cardKey })
    }

    @Test
    fun reviewCapCountsReviewLaneRepsNotFirstIntroductions() {
        val cards = (1..3).map { card("c$it", ordinal = it) }
        val states = cards.associate { it.cardKey to state(it, LearningState.NEW) }
        val logs = listOf(
            log(cards[0].cardKey, now.minusSeconds(3600), isNew = true),
            log(cards[1].cardKey, now.minusSeconds(3600), isNew = false),
            log(cards[2].cardKey, now.minusSeconds(3600), isNew = false),
        )

        val queue = builder.build(now, cards, states, logs)

        assertEquals(1, queue.newIntroducedToday)
        assertEquals(2, queue.reviewsDoneToday)
    }

    @Test
    fun orphanedCardsAreExcluded() {
        val orphan = card("o1")
        val states = mapOf(orphan.cardKey to state(orphan, LearningState.NEW, orphaned = true))

        val queue = builder.build(now, listOf(orphan), states)

        assertTrue(queue.items.isEmpty())
    }

    @Test
    fun lazyDayBoundaryUsesTheInjectedZone() {
        // 23:30 in Tokyo on 2026-09-14 is still 2026-09-14 there; the same Instant is 14:30 UTC.
        val tokyo = QueueBuilder(ZoneId.of("Asia/Tokyo"))
        val cards = listOf(card("n1"))
        val states = cards.associate { it.cardKey to state(it, LearningState.NEW) }
        val tokyoNow = Instant.parse("2026-09-14T14:30:00Z")
        val todayLog = log(cards[0].cardKey, Instant.parse("2026-09-14T02:00:00Z"), isNew = true)

        val queue = tokyo.build(tokyoNow, cards, states, listOf(todayLog), newCapPerDay = 1)

        // 02:00 UTC is 11:00 Tokyo on the same local day -> the new allowance is spent.
        assertEquals(1, queue.newIntroducedToday)
        assertEquals(0, queue.size)
    }

    @Test
    fun orderingIsLearningThenDueReviewsThenNew() {
        val learning = card("l1", ordinal = 3)
        val review = card("r1", ordinal = 2)
        val new = card("n1", ordinal = 1)
        val cards = listOf(new, review, learning)
        val states = mapOf(
            learning.cardKey to state(learning, LearningState.LEARNING, due = now.minusSeconds(30), learningStep = 0),
            review.cardKey to state(review, LearningState.REVIEW, due = now.minusSeconds(600), intervalDays = 10.0),
            new.cardKey to state(new, LearningState.NEW),
        )

        val queue = builder.build(now, cards, states)

        assertEquals(listOf("l1", "r1", "n1"), queue.items.map { it.card.stableId })
    }

    @Test
    fun defaultNewCardWithoutStateIsTreatedAsNew() {
        val fresh = card("fresh")
        val queue = builder.build(now, listOf(fresh), emptyMap())
        assertEquals(1, queue.size)
        assertEquals(QueueKind.NEW, queue.items.single().kind)
    }
}
