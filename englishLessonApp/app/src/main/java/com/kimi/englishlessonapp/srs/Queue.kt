package com.kimi.englishlessonapp.srs

import com.kimi.englishlessonapp.content.CardType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Card content in the shape the queue needs. Deliberately decoupled from Room so [QueueBuilder] is
 * a pure JVM component (the repository maps `CardEntity` to this).
 */
data class ReviewCard(
    val cardKey: String,
    val packId: String,
    val lessonKey: String,
    val type: CardType,
    val prompt: String,
    val answer: String,
    val audioText: String?,
    val stableId: String,
    val ordinal: Int = 0,
)

enum class QueueKind { NEW, LEARNING, REVIEW }

data class QueueItem(
    val card: ReviewCard,
    val state: CardState,
    val kind: QueueKind,
)

data class ReviewQueue(
    val items: List<QueueItem>,
    val newIntroducedToday: Int,
    val reviewsDoneToday: Int,
    /** Production cards whose paired recognition card is absent from the content (S5). */
    val strandedProduction: List<ReviewCard> = emptyList(),
) {
    val size: Int get() = items.size
}

/**
 * Builds one sitting's queue from durable [CardState] + card content (SPEC "Queue rules").
 *
 * Rules:
 * - `NEW` cards are capped by the remaining new-card allowance for the **local day**, counted from
 *   the first review of new cards today (`isNewCard` review logs) — the lazy day boundary.
 * - `REVIEW` cards due at or before [now] are capped by the remaining **review-lane** allowance for
 *   today (logs that are not first-time introductions).
 * - `LEARNING` / `RELEARNING` cards are included, uncapped, but only once `due <= now`; their
 *   in-session second show is driven by [ReviewSession] re-insertion, not by the queue.
 * - A `PRODUCTION` card is withheld until its paired `RECOGNITION` card (same `packId`, `lessonKey`,
 *   `stableId`) is in `REVIEW`, or in `LEARNING` past the first step. Pairing is by key, never by
 *   list position. A production card whose recognition partner is **absent**, **`SUSPENDED`**, or
 *   **orphaned** would be withheld forever, so it is reported in [ReviewQueue.strandedProduction]
 *   rather than silently dropped (S5/N3). A partner that is merely **not yet eligible** (present and
 *   `NEW`, or `LEARNING` at step 0) stays staged without being reported as stranded.
 * - `SUSPENDED`, orphaned and leech (`lapses >= LEECH_LAPSES`) cards are excluded. A leech is
 *   `SUSPENDED`; once unsuspended it returns to the queue (its `lapses` count no longer excludes it).
 *
 * Ordering is deterministic: learning first (soonest due), then due reviews (soonest due), then new
 * cards (content ordinal).
 */
class QueueBuilder(private val zoneId: ZoneId = ZoneId.systemDefault()) {

    fun build(
        now: Instant,
        cards: List<ReviewCard>,
        states: Map<String, CardState>,
        reviewLogs: List<ReviewLog> = emptyList(),
        newCapPerDay: Int = SrsConstants.NEW_CARDS_PER_DAY,
        reviewCapPerDay: Int = SrsConstants.REVIEWS_PER_DAY,
    ): ReviewQueue {
        val today = localDate(now)
        val newIntroducedToday = reviewLogs.count { it.isNewCard && localDate(it.reviewedAt) == today }
        // The ~100/day review cap counts review-lane reps (cards already introduced), not
        // first-time introductions, which are governed by the new-card cap instead.
        val reviewsDoneToday =
            reviewLogs.count { !it.isNewCard && localDate(it.reviewedAt) == today }
        val remainingNew = (newCapPerDay - newIntroducedToday).coerceAtLeast(0)
        val remainingReviews = (reviewCapPerDay - reviewsDoneToday).coerceAtLeast(0)

        val stateByKey = HashMap<String, CardState>(cards.size)
        for (card in cards) {
            stateByKey[card.cardKey] =
                states[card.cardKey] ?: CardState(cardKey = card.cardKey, state = LearningState.NEW, due = now)
        }
        val recognitionStates = HashMap<String, CardState>()
        for (card in cards) {
            if (card.type == CardType.RECOGNITION) {
                recognitionStates[pairKey(card)] = stateByKey.getValue(card.cardKey)
            }
        }

        val learning = ArrayList<QueueItem>()
        val reviews = ArrayList<QueueItem>()
        val newCards = ArrayList<QueueItem>()
        for (card in cards) {
            val state = stateByKey.getValue(card.cardKey)
            if (!isEligible(state)) continue
            when (state.state) {
                LearningState.LEARNING, LearningState.RELEARNING ->
                    if (!state.due.isAfter(now)) learning += QueueItem(card, state, QueueKind.LEARNING)

                LearningState.REVIEW ->
                    if (!state.due.isAfter(now)) reviews += QueueItem(card, state, QueueKind.REVIEW)

                LearningState.NEW ->
                    if (!isStagedOut(card, recognitionStates)) newCards += QueueItem(card, state, QueueKind.NEW)

                LearningState.SUSPENDED -> Unit
            }
        }

        learning.sortBy { it.state.due }
        reviews.sortBy { it.state.due }
        newCards.sortBy { it.card.ordinal }

        val items = learning + reviews.take(remainingReviews) + newCards.take(remainingNew)
        return ReviewQueue(items, newIntroducedToday, reviewsDoneToday, strandedProduction(cards, stateByKey))
    }

    private fun isEligible(state: CardState): Boolean =
        !state.orphaned && state.state != LearningState.SUSPENDED

    /**
     * Production cards whose recognition partner can never unlock them: the partner is absent from
     * the content, or exists but is `SUSPENDED`/orphaned (it is excluded from the queue and so can
     * never reach `REVIEW`). Surfaced instead of being withheld forever (S5/N3). A partner that is
     * present and merely not yet eligible is **not** stranded — it is staged per SPEC.
     */
    fun strandedProduction(cards: List<ReviewCard>, states: Map<String, CardState>): List<ReviewCard> {
        val recognitionStates = HashMap<String, CardState>()
        for (card in cards) {
            if (card.type == CardType.RECOGNITION) {
                states[card.cardKey]?.let { recognitionStates[pairKey(card)] = it }
            }
        }
        return cards
            .filter { it.type == CardType.PRODUCTION && recognitionUnavailable(recognitionStates[pairKey(it)]) }
            .sortedBy { it.ordinal }
    }

    private fun recognitionUnavailable(state: CardState?): Boolean =
        state == null || state.orphaned || state.state == LearningState.SUSPENDED

    private fun isStagedOut(card: ReviewCard, recognitionStates: Map<String, CardState>): Boolean {
        if (card.type != CardType.PRODUCTION) return false
        val recognition = recognitionStates[pairKey(card)]
        // An absent, suspended, or orphaned partner can never reach the unlocking state, so the
        // production card is withheld (and reported as stranded, not silently dropped) — N3.
        if (recognition == null || recognitionUnavailable(recognition)) return true
        return !(recognition.state == LearningState.REVIEW ||
            (recognition.state == LearningState.LEARNING && recognition.learningStep >= 1))
    }

    private fun pairKey(card: ReviewCard): String =
        "${card.packId}\u0000${card.lessonKey}\u0000${card.stableId}"

    private fun localDate(instant: Instant): LocalDate = instant.atZone(zoneId).toLocalDate()
}
