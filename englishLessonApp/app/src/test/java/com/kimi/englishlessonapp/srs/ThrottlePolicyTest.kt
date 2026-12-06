package com.kimi.englishlessonapp.srs

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThrottlePolicyTest {
    private val now = Instant.parse("2026-09-14T12:00:00Z")
    private val base = 10

    private fun logs(count: Int, failures: Int, at: Instant = now.minusSeconds(3600)): List<ReviewLog> =
        (0 until count).map { index ->
            ReviewLog(
                cardKey = "core/lsn1/recognition/$index",
                grade = if (index < failures) Grade.AGAIN else Grade.GOOD,
                reviewedAt = at,
                priorIntervalDays = 0.0,
                nextIntervalDays = 0.0,
                ease = 2.5,
                elapsedDays = 0,
                scheduledDays = 0,
                stability = null,
                difficulty = null,
                isNewCard = false,
            )
        }

    @Test
    fun lowRecallOverTwentyReviewsReducesTheCapAndActivatesThrottle() {
        val decision = ThrottlePolicy.evaluate(base, base, previousActive = false, now, logs(20, failures = 5))

        assertTrue(decision.throttleActive)
        assertEquals(9, decision.newCardCap)
        assertEquals(20, decision.reviews24h)
        assertEquals(0.75, decision.recall24h, 1e-9)
    }

    @Test
    fun fewerThanTwentyReviewsNeverThrottles() {
        val decision = ThrottlePolicy.evaluate(base, base, previousActive = false, now, logs(19, failures = 19))

        assertFalse(decision.throttleActive)
        assertEquals(base, decision.newCardCap)
    }

    @Test
    fun reviewAtTheWindowEdgeIsExcluded() {
        val edge = ThrottlePolicy.evaluate(
            base,
            base,
            previousActive = false,
            now,
            logs(20, failures = 20, at = now.minusSeconds(24 * 3600)),
        )
        assertEquals(0, edge.reviews24h)
        assertFalse(edge.throttleActive)
    }

    @Test
    fun highRecallAfterThrottleRecoversOneNewCard() {
        val decision = ThrottlePolicy.evaluate(base, 8, previousActive = true, now, logs(20, failures = 0))

        assertFalse(decision.throttleActive)
        assertEquals(9, decision.newCardCap)
    }

    @Test
    fun recoveryNeverExceedsTheBaseCap() {
        val decision = ThrottlePolicy.evaluate(base, base, previousActive = true, now, logs(20, failures = 0))
        assertEquals(base, decision.newCardCap)
    }

    @Test
    fun throttleFloorsTheCapAtZero() {
        val decision = ThrottlePolicy.evaluate(base, 0, previousActive = true, now, logs(20, failures = 10))
        assertTrue(decision.throttleActive)
        assertEquals(0, decision.newCardCap)
    }

    @Test
    fun sevenDayRecallIsTrackedForTrendOnly() {
        val logs = logs(20, failures = 0, at = now.minusSeconds(6 * 86_400))
        val decision = ThrottlePolicy.evaluate(base, base, previousActive = false, now, logs)
        assertEquals(1.0, decision.trend7d, 1e-9)
        assertEquals(0, decision.reviews24h)
    }

    @Test
    fun reEvaluationOnTheSameLocalDayDoesNotShiftTheCapAgain() {
        val zone = ZoneId.of("UTC")
        val today = now.atZone(zone).toLocalDate()
        val first = ThrottlePolicy.evaluate(base, base, previousActive = false, now, logs(20, failures = 5))
        assertTrue(first.throttleActive)
        assertEquals(9, first.newCardCap)
        assertEquals(today, first.evaluatedOn)

        val second = ThrottlePolicy.evaluate(
            baseCap = base,
            previousCap = first.newCardCap,
            previousActive = first.throttleActive,
            now = now,
            logs = logs(20, failures = 5),
            lastEvaluatedOn = today,
            zoneId = zone,
        )

        assertTrue(second.throttleActive)
        assertEquals(9, second.newCardCap) // unchanged: at most one transition per local day
    }

    @Test
    fun aSameDayBaseCapReductionCannotLeaveTheEffectiveCapAboveTheNewBase() {
        val zone = ZoneId.of("UTC")
        val today = now.atZone(zone).toLocalDate()

        val decision = ThrottlePolicy.evaluate(
            baseCap = 5,
            previousCap = 9, // cap stepped down earlier today against the old base of 10
            previousActive = true,
            now = now,
            logs = logs(20, failures = 5),
            lastEvaluatedOn = today,
            zoneId = zone,
        )

        // No second step today, but the lowered base still takes effect immediately.
        assertEquals(5, decision.newCardCap)
    }

    @Test
    fun aNewLocalDayAllowsOneMoreRecoveryStep() {
        val zone = ZoneId.of("UTC")
        val yesterday = now.atZone(zone).toLocalDate().minusDays(1)

        val decision = ThrottlePolicy.evaluate(
            baseCap = base,
            previousCap = 8,
            previousActive = true,
            now = now,
            logs = logs(20, failures = 0),
            lastEvaluatedOn = yesterday,
            zoneId = zone,
        )

        assertFalse(decision.throttleActive)
        assertEquals(9, decision.newCardCap) // exactly one step, not a jump to base
    }
}
