package com.kimi.englishlessonapp.srs

import java.time.Instant

/** Result of grading the current card; [priorState] is restored by undo. */
data class GradeOutcome(
    val card: ReviewCard,
    val priorState: CardState,
    val next: CardState,
    val entry: ReviewLogEntry,
    val label: String,
    val shows: Int,
    val reinserted: Boolean,
    /** Primary key of the persisted `ReviewLog` row, filled in by the repository after insert. */
    val logId: Long = 0L,
)

/**
 * Typed outcome of [ReviewSession.grade]. A duplicate/stale tap must never advance the session, so
 * callers get an explicit rejection instead of an exception or a silent double-apply.
 */
sealed interface GradeResult {
    data class Applied(val outcome: GradeOutcome) : GradeResult

    /** The queue was already empty — nothing to grade. */
    data object EmptyQueue : GradeResult

    /** The displayed card changed under the caller; refuse to grade a card that was not shown. */
    data class StaleCard(val expectedCardKey: String, val actualCardKey: String?) : GradeResult

    /** A grade is already being persisted; ignore the duplicate tap. */
    data object AlreadyInFlight : GradeResult
}

/**
 * One continuous Review sitting (SPEC "Same-day conflict"). The session owns:
 *
 * - **at most two shows per card** — a card graded into `LEARNING`/`RELEARNING` on its first show is
 *   re-inserted at the tail for one relearn pass; a second show is never re-inserted;
 * - the **same-day floor** — any due produced **on or after the second show** is floored to the next
 *   local-day start (`due = max(computedDue, nextLocalDayStart)`), so the `NEW → Again → LEARNING →
 *   Good` sequence cannot re-grind the same day;
 * - an **in-memory undo stack** of the session's prior states (no cross-session undo).
 *
 * Pure scheduler in, pure outcomes out; persistence is the repository's job.
 */
class ReviewSession(
    initialQueue: List<QueueItem>,
    private val scheduler: Scheduler,
    private val maxShowsPerSession: Int = SrsConstants.MAX_SHOWS_PER_SESSION,
    /**
     * Durable count of shows already recorded **today** per `cardKey`, derived from `ReviewLog` by
     * the repository. The same-day floor and in-session re-insertion use
     * `priorShowsToday + session shows`, so a session that ends before a card's second show still
     * floors the pending step when the next session shows it again (S1).
     */
    private val priorShowsToday: Map<String, Int> = emptyMap(),
) {
    private val queue = ArrayDeque(initialQueue)
    private val showCounts = HashMap<String, Int>()
    private val undoStack = ArrayDeque<GradeOutcome>()

    val isEmpty: Boolean get() = queue.isEmpty()
    val remaining: Int get() = queue.size
    val canUndo: Boolean get() = undoStack.isNotEmpty()

    fun current(): QueueItem? = queue.firstOrNull()

    /**
     * The scheduler's result for the current card and [grade], for the interval labels. The same-day
     * floor is applied here only from the card's **second show**, so the label matches the due the
     * session will actually schedule (a first-show leftover learning card shows its `min` step, not
     * a premature `1 d`).
     */
    fun preview(grade: Grade, now: Instant): ScheduleResult? =
        current()?.let { item ->
            val shows = (showCounts[item.card.cardKey] ?: 0) + 1
            val totalShowsToday = (priorShowsToday[item.card.cardKey] ?: 0) + shows
            scheduler.grade(item.state, grade, now, applySameDayFloor = totalShowsToday >= FLOOR_FROM_SHOW)
        }

    /**
     * Grade the current card. [expectedCardKey] (when supplied) is the card the UI displayed; if the
     * queue has moved on, the grade is rejected as [GradeResult.StaleCard] rather than applied to
     * the next card. An empty queue returns [GradeResult.EmptyQueue] instead of throwing.
     */
    fun grade(grade: Grade, now: Instant, expectedCardKey: String? = null): GradeResult {
        val item = queue.firstOrNull() ?: return GradeResult.EmptyQueue
        if (expectedCardKey != null && item.card.cardKey != expectedCardKey) {
            return GradeResult.StaleCard(expectedCardKey, item.card.cardKey)
        }
        queue.removeFirst()
        val prior = item.state
        val shows = (showCounts[prior.cardKey] ?: 0) + 1
        showCounts[prior.cardKey] = shows
        val totalShowsToday = (priorShowsToday[prior.cardKey] ?: 0) + shows

        val result = scheduler.grade(prior, grade, now, applySameDayFloor = totalShowsToday >= FLOOR_FROM_SHOW)
        val next = result.next
        var reinserted = false
        if ((next.state == LearningState.LEARNING || next.state == LearningState.RELEARNING) &&
            shows < maxShowsPerSession &&
            totalShowsToday < FLOOR_FROM_SHOW
        ) {
            queue.addLast(item.copy(state = next, kind = QueueKind.LEARNING))
            reinserted = true
        }

        val outcome = GradeOutcome(
            card = item.card,
            priorState = prior,
            next = next,
            entry = result.reviewLog,
            label = result.label,
            shows = shows,
            reinserted = reinserted,
        )
        undoStack.addLast(outcome)
        return GradeResult.Applied(outcome)
    }

    /** Records the persisted log id on the most recent outcome, so undo can delete by primary key. */
    fun attachLogId(id: Long) {
        val last = undoStack.removeLastOrNull() ?: return
        undoStack.addLast(last.copy(logId = id))
    }

    /** Undo the most recent grade in this session, restoring the card and prior state. */
    fun undo(): GradeOutcome? {
        val outcome = undoStack.removeLastOrNull() ?: return null
        if (outcome.reinserted && queue.lastOrNull()?.card?.cardKey == outcome.card.cardKey) {
            queue.removeLast()
        }
        queue.addFirst(QueueItem(outcome.card, outcome.priorState, kindOf(outcome.priorState)))
        val remainingShows = (showCounts[outcome.card.cardKey] ?: 1) - 1
        if (remainingShows <= 0) {
            showCounts.remove(outcome.card.cardKey)
        } else {
            showCounts[outcome.card.cardKey] = remainingShows
        }
        return outcome
    }

    private fun kindOf(state: CardState): QueueKind = when (state.state) {
        LearningState.NEW -> QueueKind.NEW
        LearningState.REVIEW -> QueueKind.REVIEW
        else -> QueueKind.LEARNING
    }

    private companion object {
        /** A due produced from the card's second show onward floors to the next local day. */
        const val FLOOR_FROM_SHOW = 2
    }
}
