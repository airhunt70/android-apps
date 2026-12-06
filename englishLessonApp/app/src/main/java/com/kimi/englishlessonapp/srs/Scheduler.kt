package com.kimi.englishlessonapp.srs

import java.time.Instant

/** Tunable v1 constants (SPEC "Constants (v1, tunable)"). */
object SrsConstants {
    val LEARNING_STEPS_MINUTES = listOf(1, 10)
    const val GRADUATING_INTERVAL_DAYS = 1.0
    const val EASY_INTERVAL_DAYS = 4.0
    const val EASE_START = 2.50
    const val EASE_MIN = 1.30
    const val EASE_MAX = 2.80
    const val INTERVAL_MIN_DAYS = 1.0
    const val INTERVAL_MAX_DAYS = 730.0
    const val HARD_MULTIPLIER = 1.20
    const val EASY_BONUS = 1.30
    const val LAPSE_MULTIPLIER = 0.20
    const val EASE_PENALTY_HARD = 0.15
    const val EASE_PENALTY_AGAIN = 0.20
    const val EASE_BONUS_EASY = 0.15
    const val LEECH_LAPSES = 8

    // Queue / session / habit tunables (SPEC "Queue rules" + "Defaults (v1 constants)").
    const val NEW_CARDS_PER_DAY = 10
    const val REVIEWS_PER_DAY = 100
    const val MAX_SHOWS_PER_SESSION = 2
    const val WORDS_KNOWN_MIN_INTERVAL_DAYS = 21.0
    const val WEEKLY_QUEST_TARGET_DAYS = 5
    const val WEEKLY_QUEST_WINDOW_DAYS = 7
}

data class ScheduleResult(
    val next: CardState,
    val reviewLog: ReviewLogEntry,
    val intervalDays: Double,
    /** Label shown on the grade button, e.g. `<10 min`, `1 d`, `3 d`. */
    val label: String,
)

/** Scheduling seam so the SM-2 engine can be swapped for FSRS without a schema migration. */
interface Scheduler {
    fun initial(now: Instant): CardState

    /**
     * [applySameDayFloor] is `true` for a grading on or after the card's second show; the
     * implementer floors a same-day due to the next local-day start only then, so a first-show
     * learning step is not mislabelled as `1 d`.
     */
    fun grade(state: CardState, grade: Grade, now: Instant, applySameDayFloor: Boolean = true): ScheduleResult

    /** New card with a known identity; [initial] cannot fill `cardKey` itself. */
    fun newCard(cardKey: String, now: Instant): CardState = initial(now).copy(cardKey = cardKey)

    /** Unsuspend, restoring [CardState.priorState] or falling back to `REVIEW` (SPEC). */
    fun unsuspend(state: CardState): CardState =
        if (state.state != LearningState.SUSPENDED) {
            state
        } else {
            state.copy(state = state.priorState ?: LearningState.REVIEW, priorState = null)
        }
}
