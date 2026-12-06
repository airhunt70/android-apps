package com.kimi.englishlessonapp.srs

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Recall measured over a window: successes are every grade except [Grade.AGAIN]. */
data class RecallWindow(val reviews: Int, val successes: Int) {
    val recall: Double get() = if (reviews == 0) 1.0 else successes.toDouble() / reviews
}

object Recall {
    fun window(logs: List<ReviewLog>, fromExclusive: Instant, toInclusive: Instant): RecallWindow {
        var reviews = 0
        var successes = 0
        for (log in logs) {
            val at = log.reviewedAt
            if (at.isAfter(fromExclusive) && !at.isAfter(toInclusive)) {
                reviews++
                if (log.grade != Grade.AGAIN) successes++
            }
        }
        return RecallWindow(reviews, successes)
    }
}

data class ThrottleDecision(
    /** New cards allowed today after throttling. */
    val newCardCap: Int,
    val throttleActive: Boolean,
    val recall24h: Double,
    val reviews24h: Int,
    /** 7-day recall, tracked for trend only (never gates the cap). */
    val trend7d: Double,
    /** The local date this evaluation belongs to; persisted so at most one step happens per day. */
    val evaluatedOn: LocalDate,
)

/**
 * Auto-throttle (SPEC "Queue rules" + "Defaults (v1 constants)").
 *
 * When **24h recall < [RECALL_THRESHOLD] over at least [MIN_REVIEWS]** reviews, the new-card cap is
 * reduced toward zero (min `0`) and reviews continue. Recovery adds **+1 new card** per evaluation
 * once trailing recall is back at or above the threshold, up to `baseCap` — never a jump.
 *
 * The policy is a pure one-step transition, but it is **per local day**: the caller passes the last
 * persisted [ThrottleDecision.evaluatedOn]; when [evaluate] is called again on the same local day
 * the cap is **not stepped again** and the active flag is returned unchanged, so re-entering the
 * Review tab cannot shift the cap a second time (S4). A same-day **base-cap change** still takes
 * effect, though: the effective cap is clamped to `min(previousCap, baseCap)`, so lowering
 * `newCardsPerDay` mid-day cannot leave a persisted throttle cap above the new base. The caller
 * persists [ThrottleDecision.newCardCap] / [ThrottleDecision.throttleActive] /
 * [ThrottleDecision.evaluatedOn].
 */
object ThrottlePolicy {
    const val RECALL_THRESHOLD = 0.80
    const val MIN_REVIEWS = 20
    const val WINDOW_HOURS = 24L
    const val TREND_DAYS = 7L

    fun evaluate(
        baseCap: Int,
        previousCap: Int,
        previousActive: Boolean,
        now: Instant,
        logs: List<ReviewLog>,
        lastEvaluatedOn: LocalDate? = null,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): ThrottleDecision {
        val window24 = Recall.window(logs, now.minus(WINDOW_HOURS, ChronoUnit.HOURS), now)
        val window7 = Recall.window(logs, now.minus(TREND_DAYS, ChronoUnit.DAYS), now)
        val today = now.atZone(zoneId).toLocalDate()
        val qualifies = window24.reviews >= MIN_REVIEWS
        val active = qualifies && window24.recall < RECALL_THRESHOLD
        val base = baseCap.coerceAtLeast(0)
        val previous = previousCap.coerceAtLeast(0)
        val alreadyEvaluatedToday = lastEvaluatedOn == today
        val cap = when {
            // No second throttle step today, but never let a stale cap exceed a lowered base (N2).
            alreadyEvaluatedToday -> minOf(previous, base)
            active -> (minOf(previous, base) - 1).coerceAtLeast(0)
            previousActive || previous < base -> (previous + 1).coerceAtMost(base)
            else -> base
        }
        val effectiveActive = if (alreadyEvaluatedToday) previousActive else active
        return ThrottleDecision(cap, effectiveActive, window24.recall, window24.reviews, window7.recall, today)
    }
}
