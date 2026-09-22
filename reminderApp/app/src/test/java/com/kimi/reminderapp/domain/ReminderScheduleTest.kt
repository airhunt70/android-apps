package com.kimi.reminderapp.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderScheduleTest {
    private val utc = ZoneId.of("UTC")
    private val newYork = ZoneId.of("America/New_York")
    private val quietStart = LocalTime.of(22, 0)
    private val quietEnd = LocalTime.of(7, 0)
    private val minute = 60_000L

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minuteOfHour: Int = 0): Long =
        LocalDateTime.of(year, month, day, hour, minuteOfHour)
            .atZone(utc)
            .toInstant()
            .toEpochMilli()

    private fun state(
        pending: Boolean = true,
        recurring: Boolean = true,
        repeatUntilDone: Boolean = true,
        occurrenceDate: LocalDate? = LocalDate.of(2026, 9, 12),
        scheduledAtMillis: Long? = utcMillis(2026, 9, 12, 8, 0),
        lastNotifiedAtMillis: Long? = null,
        snoozedUntilMillis: Long? = null,
        repeatCount: Int = 0,
        repeatIntervalMinutes: Int = 120,
        quietHoursStart: LocalTime = quietStart,
        quietHoursEnd: LocalTime = quietEnd,
        repeatStopTime: LocalTime? = null,
        maxRepeats: Int? = null,
    ): ReminderAlarmState = ReminderAlarmState(
        pending = pending,
        recurring = recurring,
        repeatUntilDone = repeatUntilDone,
        occurrenceDate = occurrenceDate,
        scheduledAtMillis = scheduledAtMillis,
        lastNotifiedAtMillis = lastNotifiedAtMillis,
        snoozedUntilMillis = snoozedUntilMillis,
        repeatCount = repeatCount,
        repeatIntervalMinutes = repeatIntervalMinutes,
        quietHoursStart = quietHoursStart,
        quietHoursEnd = quietHoursEnd,
        repeatStopTime = repeatStopTime,
        maxRepeats = maxRepeats,
    )

    @Test
    fun firstArmFiresAtScheduledTime() {
        val scheduled = utcMillis(2026, 9, 12, 8, 0)
        val s = state(scheduledAtMillis = scheduled)
        assertEquals(scheduled, ReminderSchedule.nextFireMillis(s))
        assertEquals(scheduled, ReminderSchedule.nextAlarmMillis(s, scheduled - minute, utc))
    }

    @Test
    fun repeatIntervalUsesRepeatIntervalMinutes() {
        val scheduled = utcMillis(2026, 9, 12, 8, 0)
        val fifteen = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            repeatIntervalMinutes = 15,
        )
        assertEquals(scheduled + 15 * minute, ReminderSchedule.nextFireMillis(fifteen))
        assertEquals(scheduled + 15 * minute, ReminderSchedule.nextAlarmMillis(fifteen, scheduled, utc))

        val thirty = fifteen.copy(repeatIntervalMinutes = 30)
        assertEquals(scheduled + 30 * minute, ReminderSchedule.nextFireMillis(thirty))
        assertEquals(scheduled + 30 * minute, ReminderSchedule.nextAlarmMillis(thirty, scheduled, utc))
    }

    @Test
    fun defaultIntervalReschedulesConsecutiveRepeatsTwoHoursApart() {
        val scheduled = utcMillis(2026, 9, 12, 8, 0)
        val firstFire = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            repeatIntervalMinutes = RepeatIntervals.DEFAULT_MINUTES,
        )
        val secondFireAt = scheduled + 120 * minute
        assertEquals(secondFireAt, ReminderSchedule.nextFireMillis(firstFire))
        assertEquals(secondFireAt, ReminderSchedule.nextAlarmMillis(firstFire, scheduled, utc))

        val secondFire = firstFire.copy(lastNotifiedAtMillis = secondFireAt, repeatCount = 1)
        val thirdFireAt = scheduled + 240 * minute
        assertEquals(thirdFireAt, ReminderSchedule.nextFireMillis(secondFire))
        assertEquals(thirdFireAt, ReminderSchedule.nextAlarmMillis(secondFire, secondFireAt, utc))
    }

    @Test
    fun stopsWhenMaxRepeatsReached() {
        val scheduled = utcMillis(2026, 9, 12, 8, 0)
        val capped = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            repeatIntervalMinutes = 30,
            repeatCount = 3,
            maxRepeats = 3,
        )
        assertNull(ReminderSchedule.nextAlarmMillis(capped, scheduled, utc))

        val belowCap = capped.copy(repeatCount = 2)
        assertEquals(
            scheduled + 30 * minute,
            ReminderSchedule.nextAlarmMillis(belowCap, scheduled, utc),
        )
    }

    @Test
    fun maxRepeatsOneAllowsTheInitialReminderPlusOneRepeat() {
        val scheduled = utcMillis(2026, 9, 12, 8, 0)
        val initiallyNotified = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            repeatIntervalMinutes = 30,
            repeatCount = 0,
            maxRepeats = 1,
        )
        assertEquals(
            scheduled + 30 * minute,
            ReminderSchedule.nextAlarmMillis(initiallyNotified, scheduled, utc),
        )

        val afterOneRepeat = initiallyNotified.copy(repeatCount = 1)
        assertNull(ReminderSchedule.nextAlarmMillis(afterOneRepeat, scheduled, utc))
    }

    @Test
    fun stopsInsideQuietHours() {
        val scheduled = utcMillis(2026, 9, 12, 20, 0)
        val s = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            repeatIntervalMinutes = 120,
        )
        assertEquals(utcMillis(2026, 9, 12, 22, 0), ReminderSchedule.nextFireMillis(s))
        assertNull(ReminderSchedule.nextAlarmMillis(s, scheduled, utc))
    }

    @Test
    fun stopsPastRepeatStopTimeButAllowsTheCutoffInstant() {
        val scheduled = utcMillis(2026, 9, 12, 19, 0)
        val past = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            repeatIntervalMinutes = 120,
            repeatStopTime = LocalTime.of(20, 0),
        )
        assertNull(ReminderSchedule.nextAlarmMillis(past, scheduled, utc))

        val atCutoff = past.copy(
            scheduledAtMillis = utcMillis(2026, 9, 12, 18, 0),
            lastNotifiedAtMillis = utcMillis(2026, 9, 12, 18, 0),
        )
        assertEquals(
            utcMillis(2026, 9, 12, 20, 0),
            ReminderSchedule.nextAlarmMillis(atCutoff, utcMillis(2026, 9, 12, 18, 0), utc),
        )
    }

    @Test
    fun stopsPastEndOfLocalDay() {
        val noQuiet = LocalTime.of(0, 0)
        val scheduled = utcMillis(2026, 9, 12, 20, 0)
        val s = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            repeatIntervalMinutes = 300,
            quietHoursStart = noQuiet,
            quietHoursEnd = noQuiet,
        )
        assertEquals(utcMillis(2026, 9, 13, 1, 0), ReminderSchedule.nextFireMillis(s))
        assertNull(ReminderSchedule.nextAlarmMillis(s, scheduled, utc))
    }

    @Test
    fun quietHoursCrossMidnight() {
        assertTrue(ReminderSchedule.isWithinQuietHours(LocalTime.of(23, 0), quietStart, quietEnd))
        assertTrue(ReminderSchedule.isWithinQuietHours(LocalTime.of(2, 0), quietStart, quietEnd))
        assertFalse(ReminderSchedule.isWithinQuietHours(LocalTime.of(7, 0), quietStart, quietEnd))
        assertFalse(ReminderSchedule.isWithinQuietHours(LocalTime.of(12, 0), quietStart, quietEnd))

        val day = LocalTime.of(9, 0)
        val evening = LocalTime.of(17, 0)
        assertTrue(ReminderSchedule.isWithinQuietHours(LocalTime.of(10, 0), day, evening))
        assertFalse(ReminderSchedule.isWithinQuietHours(LocalTime.of(8, 0), day, evening))
    }

    @Test
    fun oneShotToDoFiresOnceAndNeverRepeats() {
        val due = utcMillis(2026, 9, 12, 9, 0)
        val first = state(
            recurring = false,
            repeatUntilDone = false,
            scheduledAtMillis = due,
        )
        assertFalse(ReminderSchedule.repeats(first))
        assertEquals(due, ReminderSchedule.nextAlarmMillis(first, due - minute, utc))

        val alreadyFired = first.copy(lastNotifiedAtMillis = due)
        assertNull(ReminderSchedule.nextAlarmMillis(alreadyFired, due, utc))
    }

    @Test
    fun recurringWithoutRepeatPolicyNeverRepeats() {
        val due = utcMillis(2026, 9, 12, 9, 0)
        val s = state(repeatUntilDone = false, scheduledAtMillis = due)
        assertFalse(ReminderSchedule.repeats(s))
        assertNull(ReminderSchedule.nextAlarmMillis(s.copy(lastNotifiedAtMillis = due), due, utc))
    }

    @Test
    fun undatedOneShotIsNotScheduled() {
        val s = state(
            recurring = false,
            repeatUntilDone = false,
            occurrenceDate = null,
            scheduledAtMillis = null,
        )
        assertNull(ReminderSchedule.nextFireMillis(s))
        assertNull(ReminderSchedule.nextAlarmMillis(s, 0L, utc))
    }

    @Test
    fun snoozeTakesPrecedenceOverRepeatInterval() {
        val scheduled = utcMillis(2026, 9, 12, 8, 0)
        val snoozedUntil = scheduled + 30 * minute
        val s = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            snoozedUntilMillis = snoozedUntil,
            repeatIntervalMinutes = 120,
        )
        assertEquals(snoozedUntil, ReminderSchedule.nextFireMillis(s))
        assertEquals(snoozedUntil, ReminderSchedule.nextAlarmMillis(s, scheduled, utc))
    }

    @Test
    fun terminalOccurrenceIsNotScheduled() {
        val scheduled = utcMillis(2026, 9, 12, 8, 0)
        val s = state(pending = false, scheduledAtMillis = scheduled)
        assertNull(ReminderSchedule.nextAlarmMillis(s, scheduled - minute, utc))
    }

    @Test
    fun dstSpringForwardAddsAbsoluteInterval() {
        val scheduled = Instant.parse("2026-03-08T05:30:00Z").toEpochMilli()
        val s = state(
            occurrenceDate = LocalDate.of(2026, 3, 8),
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            repeatIntervalMinutes = 120,
            quietHoursStart = LocalTime.of(0, 0),
            quietHoursEnd = LocalTime.of(0, 0),
        )
        val expected = Instant.parse("2026-03-08T07:30:00Z").toEpochMilli()
        assertEquals(expected, ReminderSchedule.nextFireMillis(s))
        assertEquals(expected, ReminderSchedule.nextAlarmMillis(s, scheduled, newYork))
    }

    @Test
    fun dstGapLocalTimeResolvesForward() {
        val resolved = ReminderSchedule.localTimeOn(
            LocalDate.of(2026, 3, 8),
            LocalTime.of(2, 30),
            newYork,
        )
        assertEquals(
            Instant.parse("2026-03-08T07:30:00Z").toEpochMilli(),
            resolved,
        )
    }

    @Test
    fun dstFallBackLocalTimeResolvesToEarlierOffset() {
        val resolved = ReminderSchedule.localTimeOn(
            LocalDate.of(2026, 11, 1),
            LocalTime.of(1, 30),
            newYork,
        )
        assertEquals(
            Instant.parse("2026-11-01T05:30:00Z").toEpochMilli(),
            resolved,
        )
    }

    @Test
    fun initialFireInsideQuietHoursIsArmed() {
        val scheduled = utcMillis(2026, 9, 12, 6, 30)
        val s = state(scheduledAtMillis = scheduled)
        assertEquals(scheduled, ReminderSchedule.nextAlarmMillis(s, utcMillis(2026, 9, 12, 6, 0), utc))
        assertEquals(
            scheduled,
            ReminderSchedule.nextAlarmMillis(s, utcMillis(2026, 9, 12, 6, 45), utc),
        )
    }

    @Test
    fun repeatInsideQuietHoursIsStopped() {
        val scheduled = utcMillis(2026, 9, 12, 4, 0)
        val s = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            repeatIntervalMinutes = 120,
        )
        assertEquals(utcMillis(2026, 9, 12, 6, 0), ReminderSchedule.nextFireMillis(s))
        assertNull(ReminderSchedule.nextAlarmMillis(s, scheduled, utc))
    }

    @Test
    fun initialFireBeforeStopTimeIsArmed() {
        val scheduled = utcMillis(2026, 9, 12, 6, 30)
        val s = state(
            scheduledAtMillis = scheduled,
            repeatStopTime = LocalTime.of(7, 0),
        )
        assertEquals(scheduled, ReminderSchedule.nextAlarmMillis(s, utcMillis(2026, 9, 12, 6, 0), utc))
    }

    @Test
    fun initialFireAfterStopTimeIsNotArmedButAtCutoffIs() {
        val late = state(
            scheduledAtMillis = utcMillis(2026, 9, 12, 8, 0),
            repeatStopTime = LocalTime.of(7, 0),
        )
        assertNull(ReminderSchedule.nextAlarmMillis(late, utcMillis(2026, 9, 12, 7, 30), utc))

        val atCutoff = state(
            scheduledAtMillis = utcMillis(2026, 9, 12, 7, 0),
            repeatStopTime = LocalTime.of(7, 0),
        )
        assertEquals(
            utcMillis(2026, 9, 12, 7, 0),
            ReminderSchedule.nextAlarmMillis(atCutoff, utcMillis(2026, 9, 12, 6, 30), utc),
        )
    }

    @Test
    fun nextOccurrenceDateUsesTodayWhileTimeIsAhead() {
        val today = LocalDate.of(2026, 9, 12)
        val now = utcMillis(2026, 9, 12, 7, 0)
        assertEquals(
            today,
            ReminderSchedule.nextOccurrenceDate(today, LocalTime.of(8, 0), now, utc),
        )
    }

    @Test
    fun nextOccurrenceDateRollsToNextDayAfterTimePassed() {
        val today = LocalDate.of(2026, 9, 12)
        val now = utcMillis(2026, 9, 12, 9, 0)
        assertEquals(
            today.plusDays(1),
            ReminderSchedule.nextOccurrenceDate(today, LocalTime.of(8, 0), now, utc),
        )
    }

    @Test
    fun localTimeOfReturnsWallClockInZone() {
        val instant = Instant.parse("2026-09-12T12:30:00Z").toEpochMilli()
        assertEquals(LocalTime.of(12, 30), ReminderSchedule.localTimeOf(instant, utc))
        assertEquals(LocalTime.of(8, 30), ReminderSchedule.localTimeOf(instant, newYork))
    }

    @Test
    fun localTimeOfTracksDstOffset() {
        val beforeGap = Instant.parse("2026-03-08T06:30:00Z").toEpochMilli()
        val afterGap = Instant.parse("2026-03-08T07:30:00Z").toEpochMilli()
        assertEquals(LocalTime.of(1, 30), ReminderSchedule.localTimeOf(beforeGap, newYork))
        assertEquals(LocalTime.of(3, 30), ReminderSchedule.localTimeOf(afterGap, newYork))
    }

    @Test
    fun snoozeTargetUsesDefaultWhenNoCutoff() {
        val scheduled = utcMillis(2026, 9, 12, 8, 0)
        val s = state(scheduledAtMillis = scheduled)
        val now = utcMillis(2026, 9, 12, 9, 0)
        assertEquals(now + 30 * minute, ReminderSchedule.snoozeTarget(s, now, utc))
    }

    @Test
    fun snoozeTargetClampsToEndOfActiveWindow() {
        val s = state(
            scheduledAtMillis = utcMillis(2026, 9, 12, 23, 45),
            repeatStopTime = LocalTime.of(23, 50),
        )
        val now = utcMillis(2026, 9, 12, 23, 48)
        assertEquals(
            utcMillis(2026, 9, 12, 23, 50),
            ReminderSchedule.snoozeTarget(s, now, utc),
        )
    }

    @Test
    fun snoozeTargetDroppedOnceWindowClosed() {
        val s = state(
            scheduledAtMillis = utcMillis(2026, 9, 12, 20, 0),
            repeatStopTime = LocalTime.of(21, 0),
        )
        assertNull(ReminderSchedule.snoozeTarget(s, utcMillis(2026, 9, 12, 21, 30), utc))
    }

    @Test
    fun snoozeTargetRefusedAtMaxRepeats() {
        val s = state(
            scheduledAtMillis = utcMillis(2026, 9, 12, 8, 0),
            lastNotifiedAtMillis = utcMillis(2026, 9, 12, 8, 0),
            repeatCount = 3,
            maxRepeats = 3,
        )
        assertNull(ReminderSchedule.snoozeTarget(s, utcMillis(2026, 9, 12, 9, 0), utc))
    }

    @Test
    fun snoozeTargetAllowedBelowMaxRepeats() {
        val s = state(
            scheduledAtMillis = utcMillis(2026, 9, 12, 8, 0),
            lastNotifiedAtMillis = utcMillis(2026, 9, 12, 8, 0),
            repeatCount = 2,
            maxRepeats = 3,
        )
        val now = utcMillis(2026, 9, 12, 9, 0)
        assertEquals(now + 30 * minute, ReminderSchedule.snoozeTarget(s, now, utc))
    }

    @Test
    fun snoozeTargetClampedToCutoffBelowMaxRepeats() {
        val s = state(
            scheduledAtMillis = utcMillis(2026, 9, 12, 23, 45),
            lastNotifiedAtMillis = utcMillis(2026, 9, 12, 23, 45),
            repeatCount = 1,
            maxRepeats = 3,
            repeatStopTime = LocalTime.of(23, 50),
        )
        assertEquals(
            utcMillis(2026, 9, 12, 23, 50),
            ReminderSchedule.snoozeTarget(s, utcMillis(2026, 9, 12, 23, 48), utc),
        )
    }

    @Test
    fun initialFireDelayedPastCutoffIsNotArmed() {
        val s = state(
            scheduledAtMillis = utcMillis(2026, 9, 12, 19, 0),
            repeatStopTime = LocalTime.of(20, 0),
        )
        assertNull(ReminderSchedule.nextAlarmMillis(s, utcMillis(2026, 9, 12, 21, 0), utc))
    }

    @Test
    fun shouldNotifyOnFireAllowsInitialInsideQuietHours() {
        val s = state(scheduledAtMillis = utcMillis(2026, 9, 12, 6, 30))
        assertTrue(ReminderSchedule.shouldNotifyOnFire(s, utcMillis(2026, 9, 12, 6, 45), utc))
    }

    @Test
    fun shouldNotifyOnFireDropsRepeatInsideQuietHours() {
        val scheduled = utcMillis(2026, 9, 12, 20, 0)
        val s = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            repeatIntervalMinutes = 120,
        )
        assertFalse(ReminderSchedule.shouldNotifyOnFire(s, utcMillis(2026, 9, 12, 22, 10), utc))
    }

    @Test
    fun shouldNotifyOnFireDropsDelayedInitialPastCutoff() {
        val s = state(
            scheduledAtMillis = utcMillis(2026, 9, 12, 19, 0),
            repeatStopTime = LocalTime.of(20, 0),
        )
        assertFalse(ReminderSchedule.shouldNotifyOnFire(s, utcMillis(2026, 9, 12, 21, 0), utc))
    }

    @Test
    fun shouldNotifyOnFireAllowsExplicitSnoozeInsideQuietHours() {
        val scheduled = utcMillis(2026, 9, 12, 20, 0)
        val snoozedUntil = utcMillis(2026, 9, 12, 22, 30)
        val s = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            snoozedUntilMillis = snoozedUntil,
        )
        assertTrue(ReminderSchedule.shouldNotifyOnFire(s, snoozedUntil, utc))
    }

    @Test
    fun suppressedRecurringFireWithNoNextFireAdvancesChain() {
        val scheduled = utcMillis(2026, 9, 12, 20, 0)
        // A repeat that lands at 22:00 in quiet hours has no armable next fire.
        val stopped = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            repeatIntervalMinutes = 120,
        )
        assertNull(ReminderSchedule.nextAlarmMillis(stopped, scheduled, utc))
        assertTrue(ReminderSchedule.shouldAdvanceChainAfterFire(stopped, scheduled, utc))

        // A one-shot never recurs, so a closed window has no chain to advance.
        val oneShot = state(
            recurring = false,
            repeatUntilDone = false,
            occurrenceDate = null,
            scheduledAtMillis = utcMillis(2026, 9, 12, 19, 0),
            repeatStopTime = LocalTime.of(20, 0),
        )
        assertFalse(
            ReminderSchedule.shouldAdvanceChainAfterFire(
                oneShot,
                utcMillis(2026, 9, 12, 21, 0),
                utc,
            ),
        )
    }

    @Test
    fun pastDayOccurrenceIsExpiredOnClosedWindow() {
        val today = LocalDate.of(2026, 9, 13)
        assertTrue(ReminderSchedule.shouldExpireClosedOccurrence(LocalDate.of(2026, 9, 12), today))
        assertFalse(ReminderSchedule.shouldExpireClosedOccurrence(today, today))
        assertFalse(ReminderSchedule.shouldExpireClosedOccurrence(null, today))
    }

    @Test
    fun dozeDelayedFirstFireInsideQuietHoursIsDelivered() {
        // Scheduled 21:30 but Doze delayed the fire to 22:10, inside quiet hours (22:00-07:00).
        // The user's explicit first fire is always delivered; only repeats are suppressed.
        val s = state(scheduledAtMillis = utcMillis(2026, 9, 12, 21, 30))
        assertTrue(ReminderSchedule.shouldNotifyOnFire(s, utcMillis(2026, 9, 12, 22, 10), utc))
        assertEquals(
            utcMillis(2026, 9, 12, 21, 30),
            ReminderSchedule.nextAlarmMillis(s, utcMillis(2026, 9, 12, 22, 10), utc),
        )
    }

    @Test
    fun snoozeIntoQuietHoursSurvivesRearm() {
        val scheduled = utcMillis(2026, 9, 12, 21, 30)
        val snoozedUntil = utcMillis(2026, 9, 12, 22, 30)
        val s = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            snoozedUntilMillis = snoozedUntil,
            repeatIntervalMinutes = 120,
        )
        // 22:30 is inside quiet hours (22:00-07:00), but the user's explicit snooze is honored.
        assertEquals(
            snoozedUntil,
            ReminderSchedule.nextAlarmMillis(s, utcMillis(2026, 9, 12, 22, 0), utc),
        )
    }

    @Test
    fun snoozePastCutoffIsDropped() {
        val s = state(
            scheduledAtMillis = utcMillis(2026, 9, 12, 18, 0),
            lastNotifiedAtMillis = utcMillis(2026, 9, 12, 18, 0),
            snoozedUntilMillis = utcMillis(2026, 9, 12, 22, 0),
            repeatStopTime = LocalTime.of(20, 0),
        )
        assertNull(ReminderSchedule.nextAlarmMillis(s, utcMillis(2026, 9, 12, 19, 0), utc))
    }

    @Test
    fun snoozeStillStopsAtMaxRepeats() {
        val scheduled = utcMillis(2026, 9, 12, 21, 30)
        val s = state(
            scheduledAtMillis = scheduled,
            lastNotifiedAtMillis = scheduled,
            snoozedUntilMillis = utcMillis(2026, 9, 12, 22, 30),
            repeatCount = 3,
            maxRepeats = 3,
        )
        assertNull(ReminderSchedule.nextAlarmMillis(s, utcMillis(2026, 9, 12, 22, 0), utc))
    }
}
