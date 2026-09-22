package com.kimi.reminderapp.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class ReminderAlarmState(
    val pending: Boolean,
    val recurring: Boolean,
    val repeatUntilDone: Boolean,
    val occurrenceDate: LocalDate?,
    val scheduledAtMillis: Long?,
    val lastNotifiedAtMillis: Long?,
    val snoozedUntilMillis: Long?,
    val repeatCount: Int,
    val repeatIntervalMinutes: Int,
    val quietHoursStart: LocalTime,
    val quietHoursEnd: LocalTime,
    val repeatStopTime: LocalTime?,
    val maxRepeats: Int?,
)

object ReminderSchedule {
    const val DEFAULT_REPEAT_INTERVAL_MINUTES = 120
    const val DEFAULT_SNOOZE_MINUTES = 30
    const val MILLIS_PER_MINUTE = 60_000L

    fun repeatIntervalMillis(minutes: Int): Long =
        minutes.coerceAtLeast(1).toLong() * MILLIS_PER_MINUTE

    fun snoozeUntilMillis(
        nowMillis: Long,
        minutes: Int = DEFAULT_SNOOZE_MINUTES,
    ): Long = nowMillis + minutes.coerceAtLeast(1).toLong() * MILLIS_PER_MINUTE

    /**
     * Target instant for an explicit Snooze, clamped to the end of the occurrence's active
     * window so a late snooze cannot spill past the task's end-of-day cutoff. Returns null when
     * that window has already closed or the repeat cap is already reached: the snooze is dropped
     * rather than reviving a stale alarm (the still-pending occurrence then surfaces in the next
     * daily review).
     */
    fun snoozeTarget(
        state: ReminderAlarmState,
        nowMillis: Long,
        zone: ZoneId,
        minutes: Int = DEFAULT_SNOOZE_MINUTES,
    ): Long? {
        if (isAtMaxRepeats(state)) return null
        val requested = snoozeUntilMillis(nowMillis, minutes)
        val cutoff = endOfActiveWindowMillis(state, zone) ?: return requested
        if (nowMillis >= cutoff) return null
        return minOf(requested, cutoff)
    }

    /**
     * Whether a firing alarm should actually post at [nowMillis]. A Doze-delayed fire past the
     * occurrence's end-of-day cutoff is dropped; a delayed repeated nag inside quiet hours is
     * dropped too. The user's explicit first fire is always delivered (quiet hours only stop
     * repeats), and an explicit Snooze is bounded only by the end-of-day cutoff.
     */
    fun shouldNotifyOnFire(state: ReminderAlarmState, nowMillis: Long, zone: ZoneId): Boolean {
        if (isPastActiveWindow(state, nowMillis, zone)) return false
        if (state.snoozedUntilMillis != null) return true
        if (state.lastNotifiedAtMillis == null) return true
        val time = localTimeOf(nowMillis, zone)
        return !isWithinQuietHours(time, state.quietHoursStart, state.quietHoursEnd)
    }

    fun repeats(state: ReminderAlarmState): Boolean =
        state.recurring && state.repeatUntilDone

    fun nextFireMillis(state: ReminderAlarmState): Long? =
        state.snoozedUntilMillis
            ?: state.lastNotifiedAtMillis?.plus(
                repeatIntervalMillis(state.repeatIntervalMinutes),
            )
            ?: state.scheduledAtMillis

    fun nextAlarmMillis(state: ReminderAlarmState, nowMillis: Long, zone: ZoneId): Long? {
        if (!state.pending) return null
        val next = nextFireMillis(state) ?: return null
        if (!repeats(state)) {
            val alreadyFired = state.lastNotifiedAtMillis != null && state.snoozedUntilMillis == null
            return if (alreadyFired) null else next
        }
        val isInitialFire = state.lastNotifiedAtMillis == null &&
            state.snoozedUntilMillis == null
        if (isInitialFire) {
            // Quiet hours exist to stop repeated nags, never the user's explicitly
            // chosen first fire. Only an end-of-day stop time can place the first
            // fire outside the active window; compare the effective fire instant so a
            // Doze-delayed catch-up after the cutoff is not armed.
            val effective = maxOf(next, nowMillis)
            return if (isPastActiveWindow(state, effective, zone)) null else next
        }
        if (state.snoozedUntilMillis != null) {
            // An explicit Snooze is honored even inside quiet hours (matching
            // shouldNotifyOnFire); only the end-of-day cutoff and maxRepeats stop it.
            return if (isPastCapOrCutoff(state, next, nowMillis, zone)) null else next
        }
        return if (isStopped(state, next, nowMillis, zone)) null else next
    }

    fun isPastActiveWindow(state: ReminderAlarmState, atMillis: Long, zone: ZoneId): Boolean {
        val cutoff = endOfActiveWindowMillis(state, zone) ?: return false
        return atMillis > cutoff
    }

    /**
     * Whether a suppressed fire must still advance the chain. A closed window leaves a
     * recurring task with no armable next fire; the caller must run the idempotent scheduler so
     * the next occurrence is materialized and armed even though the app was never opened.
     * One-shot occurrences never recur, so there is nothing to advance.
     */
    fun shouldAdvanceChainAfterFire(
        state: ReminderAlarmState,
        nowMillis: Long,
        zone: ZoneId,
    ): Boolean = state.recurring && nextAlarmMillis(state, nowMillis, zone) == null

    /**
     * A closed-window occurrence from a past local day is stale and must be expired so the
     * materializer skips it and advances; a same-day occurrence stays PENDING so the next daily
     * review still surfaces it.
     */
    fun shouldExpireClosedOccurrence(occurrenceDate: LocalDate?, today: LocalDate): Boolean =
        occurrenceDate != null && occurrenceDate < today

    fun nextOccurrenceDate(
        today: LocalDate,
        scheduledTime: LocalTime,
        nowMillis: Long,
        zone: ZoneId,
    ): LocalDate = if (localTimeOn(today, scheduledTime, zone) > nowMillis) {
        today
    } else {
        today.plusDays(1)
    }

    fun isStopped(
        state: ReminderAlarmState,
        nextFireMillis: Long,
        nowMillis: Long,
        zone: ZoneId,
    ): Boolean {
        if (isPastCapOrCutoff(state, nextFireMillis, nowMillis, zone)) return true
        val effective = maxOf(nextFireMillis, nowMillis)
        val effectiveTime = Instant.ofEpochMilli(effective).atZone(zone).toLocalTime()
        return isWithinQuietHours(effectiveTime, state.quietHoursStart, state.quietHoursEnd)
    }

    /**
     * Stop conditions that apply even to an explicit Snooze: the per-occurrence repeat cap and
     * the end-of-day cutoff. Quiet hours are intentionally excluded here.
     */
    private fun isPastCapOrCutoff(
        state: ReminderAlarmState,
        nextFireMillis: Long,
        nowMillis: Long,
        zone: ZoneId,
    ): Boolean {
        if (isAtMaxRepeats(state)) return true
        val effective = maxOf(nextFireMillis, nowMillis)
        val cutoff = endOfActiveWindowMillis(state, zone)
        return cutoff != null && effective > cutoff
    }

    fun isAtMaxRepeats(state: ReminderAlarmState): Boolean =
        state.maxRepeats != null && state.repeatCount >= state.maxRepeats

    fun endOfActiveWindowMillis(state: ReminderAlarmState, zone: ZoneId): Long? {
        val day = state.occurrenceDate
            ?: state.scheduledAtMillis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            ?: return null
        val cutoffTime = state.repeatStopTime ?: LocalTime.MAX
        return day.atTime(cutoffTime).atZone(zone).toInstant().toEpochMilli()
    }

    fun isWithinQuietHours(time: LocalTime, start: LocalTime, end: LocalTime): Boolean {
        if (start == end) return false
        return if (start < end) {
            time >= start && time < end
        } else {
            time >= start || time < end
        }
    }

    fun localTimeOn(date: LocalDate, time: LocalTime, zone: ZoneId): Long =
        date.atTime(time).atZone(zone).toInstant().toEpochMilli()

    fun localTimeOf(epochMillis: Long, zone: ZoneId): LocalTime =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalTime()
}
