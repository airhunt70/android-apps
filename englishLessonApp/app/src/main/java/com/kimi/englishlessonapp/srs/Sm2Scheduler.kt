package com.kimi.englishlessonapp.srs

import com.kimi.englishlessonapp.srs.SrsConstants.EASE_BONUS_EASY
import com.kimi.englishlessonapp.srs.SrsConstants.EASE_MAX
import com.kimi.englishlessonapp.srs.SrsConstants.EASE_MIN
import com.kimi.englishlessonapp.srs.SrsConstants.EASE_PENALTY_AGAIN
import com.kimi.englishlessonapp.srs.SrsConstants.EASE_PENALTY_HARD
import com.kimi.englishlessonapp.srs.SrsConstants.EASY_BONUS
import com.kimi.englishlessonapp.srs.SrsConstants.EASY_INTERVAL_DAYS
import com.kimi.englishlessonapp.srs.SrsConstants.GRADUATING_INTERVAL_DAYS
import com.kimi.englishlessonapp.srs.SrsConstants.HARD_MULTIPLIER
import com.kimi.englishlessonapp.srs.SrsConstants.INTERVAL_MAX_DAYS
import com.kimi.englishlessonapp.srs.SrsConstants.INTERVAL_MIN_DAYS
import com.kimi.englishlessonapp.srs.SrsConstants.LAPSE_MULTIPLIER
import com.kimi.englishlessonapp.srs.SrsConstants.LEARNING_STEPS_MINUTES
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Hand-rolled SM-2 scheduler (SPEC "SM-2 state machine"). Pure: all time comes in as [Instant]
 * arguments; only the [ZoneId] used for the same-day floor is injected.
 *
 * **Same-day floor interpretation.** The card's "second show" is any grading whose prior state is
 * not [LearningState.NEW]; any due computed on such a grading that would land before the next local
 * day start is floored to that start. [grade]'s `applySameDayFloor` flag lets the session withhold
 * the floor on a first show (including a leftover learning card), while the default keeps the
 * scheduler's standalone behavior for direct callers. First-show learning steps are left untouched
 * so they can re-insert the card within the session.
 */
class Sm2Scheduler(
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) : Scheduler {

    override fun initial(now: Instant): CardState = CardState(
        cardKey = "",
        state = LearningState.NEW,
        priorState = null,
        orphaned = false,
        due = now,
        intervalDays = 0.0,
        ease = SrsConstants.EASE_START,
        stability = null,
        difficulty = null,
        elapsedDays = 0,
        scheduledDays = 0,
        reps = 0,
        lapses = 0,
        learningStep = -1,
        lastReviewedAt = null,
    )

    /** Convenience for callers that know the card identity ([Scheduler.initial] cannot fill it). */
    override fun newCard(cardKey: String, now: Instant): CardState = initial(now).copy(cardKey = cardKey)

    override fun grade(
        state: CardState,
        grade: Grade,
        now: Instant,
        applySameDayFloor: Boolean,
    ): ScheduleResult {
        require(state.state != LearningState.SUSPENDED) {
            "SUSPENDED cards are not gradeable; unsuspend first"
        }

        val elapsedDays = state.lastReviewedAt
            ?.let { ChronoUnit.DAYS.between(it, now) }
            ?.coerceAtLeast(0)
            ?.toInt() ?: 0
        val scheduledDays =
            if (state.state == LearningState.REVIEW || state.state == LearningState.RELEARNING) {
                Math.round(state.intervalDays).toInt()
            } else {
                0
            }

        var nextRaw: CardState
        var stepMinutes: Int? = null

        when (state.state) {
            LearningState.NEW -> when (grade) {
                Grade.AGAIN -> {
                    nextRaw = state.copy(
                        state = LearningState.LEARNING,
                        priorState = null,
                        learningStep = 0,
                        intervalDays = 0.0,
                        due = now.plusSeconds(60),
                    )
                    stepMinutes = LEARNING_STEPS_MINUTES[0]
                }
                Grade.HARD, Grade.GOOD -> {
                    nextRaw = state.copy(
                        state = LearningState.LEARNING,
                        priorState = null,
                        learningStep = 1,
                        intervalDays = 0.0,
                        due = now.plusSeconds(600),
                    )
                    stepMinutes = LEARNING_STEPS_MINUTES[1]
                }
                Grade.EASY -> nextRaw = state.copy(
                    state = LearningState.REVIEW,
                    priorState = null,
                    learningStep = -1,
                    intervalDays = EASY_INTERVAL_DAYS,
                    due = plusDays(now, EASY_INTERVAL_DAYS),
                )
            }

            LearningState.LEARNING, LearningState.RELEARNING -> {
                val stepIndex = state.learningStep.coerceIn(0, LEARNING_STEPS_MINUTES.lastIndex)
                // RELEARNING re-steps must not lose the reduced interval stored on entry: Good/Easy
                // later exits at it. LEARNING always starts at 0 and graduates to a fixed interval.
                val intervalDays = if (state.state == LearningState.RELEARNING) state.intervalDays else 0.0
                when (grade) {
                    Grade.AGAIN -> {
                        nextRaw = state.copy(
                            state = state.state,
                            priorState = null,
                            learningStep = 0,
                            intervalDays = intervalDays,
                            due = now.plusSeconds(60),
                        )
                        stepMinutes = LEARNING_STEPS_MINUTES[0]
                    }
                    Grade.HARD -> {
                        val minutes = LEARNING_STEPS_MINUTES[stepIndex]
                        nextRaw = state.copy(
                            state = state.state,
                            priorState = null,
                            learningStep = stepIndex,
                            intervalDays = intervalDays,
                            due = now.plusSeconds(minutes * 60L),
                        )
                        stepMinutes = minutes
                    }
                    Grade.GOOD -> {
                        if (state.state == LearningState.RELEARNING) {
                            nextRaw = exitRelearning(state, now)
                        } else if (stepIndex < LEARNING_STEPS_MINUTES.lastIndex) {
                            val nextStep = stepIndex + 1
                            val minutes = LEARNING_STEPS_MINUTES[nextStep]
                            nextRaw = state.copy(
                                state = LearningState.LEARNING,
                                priorState = null,
                                learningStep = nextStep,
                                intervalDays = 0.0,
                                due = now.plusSeconds(minutes * 60L),
                            )
                            stepMinutes = minutes
                        } else {
                            nextRaw = state.copy(
                                state = LearningState.REVIEW,
                                priorState = null,
                                learningStep = -1,
                                intervalDays = GRADUATING_INTERVAL_DAYS,
                                due = plusDays(now, GRADUATING_INTERVAL_DAYS),
                            )
                        }
                    }
                    Grade.EASY -> {
                        nextRaw = if (state.state == LearningState.RELEARNING) {
                            exitRelearning(state, now)
                        } else {
                            state.copy(
                                state = LearningState.REVIEW,
                                priorState = null,
                                learningStep = -1,
                                intervalDays = EASY_INTERVAL_DAYS,
                                due = plusDays(now, EASY_INTERVAL_DAYS),
                            )
                        }
                    }
                }
            }

            LearningState.REVIEW -> {
                val prior = state.intervalDays
                when (grade) {
                    Grade.AGAIN -> {
                        val eased = clampEase(state.ease - EASE_PENALTY_AGAIN)
                        val interval = maxOf(INTERVAL_MIN_DAYS, roundDays(prior * LAPSE_MULTIPLIER))
                        val lapses = state.lapses + 1
                        // Entering RELEARNING schedules the 10-min relearn step (the reduced
                        // interval is stored for graduation, not used as the due).
                        val relearnMinutes = LEARNING_STEPS_MINUTES[1]
                        val relearnDue = now.plusSeconds(relearnMinutes * 60L)
                        nextRaw = if (lapses >= SrsConstants.LEECH_LAPSES) {
                            state.copy(
                                state = LearningState.SUSPENDED,
                                priorState = LearningState.RELEARNING,
                                learningStep = 1,
                                intervalDays = interval,
                                ease = eased,
                                lapses = lapses,
                                due = relearnDue,
                            )
                        } else {
                            state.copy(
                                state = LearningState.RELEARNING,
                                priorState = null,
                                learningStep = 1,
                                intervalDays = interval,
                                ease = eased,
                                lapses = lapses,
                                due = relearnDue,
                            )
                        }
                        stepMinutes = relearnMinutes
                    }
                    Grade.HARD -> {
                        val eased = clampEase(state.ease - EASE_PENALTY_HARD)
                        val interval = clampInterval(roundDays(prior * HARD_MULTIPLIER))
                        nextRaw = state.copy(
                            state = LearningState.REVIEW,
                            priorState = null,
                            learningStep = -1,
                            intervalDays = interval,
                            ease = eased,
                            due = plusDays(now, interval),
                        )
                    }
                    Grade.GOOD -> {
                        val interval = clampInterval(roundDays(prior * state.ease))
                        nextRaw = state.copy(
                            state = LearningState.REVIEW,
                            priorState = null,
                            learningStep = -1,
                            intervalDays = interval,
                            ease = state.ease,
                            due = plusDays(now, interval),
                        )
                    }
                    Grade.EASY -> {
                        val eased = clampEase(state.ease + EASE_BONUS_EASY)
                        val interval = clampInterval(roundDays(prior * state.ease * EASY_BONUS))
                        nextRaw = state.copy(
                            state = LearningState.REVIEW,
                            priorState = null,
                            learningStep = -1,
                            intervalDays = interval,
                            ease = eased,
                            due = plusDays(now, interval),
                        )
                    }
                }
            }

            LearningState.SUSPENDED -> error("unreachable: SUSPENDED handled above")
        }

        nextRaw = nextRaw.copy(
            reps = state.reps + 1,
            elapsedDays = elapsedDays,
            scheduledDays = scheduledDays,
            lastReviewedAt = now,
        )

        val nextDayStart = nextLocalDayStart(now)
        val floorApplied =
            applySameDayFloor && state.state != LearningState.NEW && nextRaw.due.isBefore(nextDayStart)
        val next = if (floorApplied) nextRaw.copy(due = nextDayStart) else nextRaw

        val label = when {
            floorApplied -> "1 d"
            stepMinutes != null -> "<$stepMinutes min"
            else -> "${Math.round(next.intervalDays).coerceAtLeast(1).toInt()} d"
        }

        val entry = ReviewLogEntry(
            cardKey = state.cardKey,
            grade = grade,
            reviewedAt = now,
            priorIntervalDays = state.intervalDays,
            nextIntervalDays = next.intervalDays,
            ease = next.ease,
            elapsedDays = elapsedDays,
            scheduledDays = scheduledDays,
            stability = null,
            difficulty = null,
            isNewCard = state.state == LearningState.NEW,
        )
        return ScheduleResult(next = next, reviewLog = entry, intervalDays = next.intervalDays, label = label)
    }

    /** Exit `RELEARNING` to `REVIEW` at the reduced interval stored on entry. */
    private fun exitRelearning(state: CardState, now: Instant): CardState {
        val interval = clampInterval(state.intervalDays)
        return state.copy(
            state = LearningState.REVIEW,
            priorState = null,
            learningStep = -1,
            intervalDays = interval,
            due = plusDays(now, interval),
        )
    }

    /** Unsuspend, restoring [CardState.priorState] or falling back to `REVIEW` (SPEC). */
    override fun unsuspend(state: CardState): CardState =
        if (state.state != LearningState.SUSPENDED) {
            state
        } else {
            state.copy(state = state.priorState ?: LearningState.REVIEW, priorState = null)
        }

    private fun nextLocalDayStart(now: Instant): Instant =
        now.atZone(zoneId).toLocalDate().plusDays(1).atStartOfDay(zoneId).toInstant()

    private fun plusDays(from: Instant, days: Double): Instant =
        from.atZone(zoneId).plusDays(days.toLong()).toInstant()

    private fun roundDays(days: Double): Double = Math.round(days).toDouble()

    private fun clampInterval(days: Double): Double = days.coerceIn(INTERVAL_MIN_DAYS, INTERVAL_MAX_DAYS)

    private fun clampEase(ease: Double): Double = ease.coerceIn(EASE_MIN, EASE_MAX)
}
