@file:Suppress("ObsoleteSdkInt")

package com.kimi.reminderapp.scheduling

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.annotation.VisibleForTesting
import com.kimi.reminderapp.MainActivity
import com.kimi.reminderapp.data.local.NagPolicy
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.data.local.ScheduleType
import com.kimi.reminderapp.data.local.TaskEntity
import com.kimi.reminderapp.domain.ReminderAlarmState
import com.kimi.reminderapp.domain.ReminderSchedule
import com.kimi.reminderapp.notifications.Notifications
import java.time.ZoneId

class AlarmScheduler(private val context: Context) {
    private val alarmManager: AlarmManager? = context.getSystemService(AlarmManager::class.java)

    @VisibleForTesting
    internal var setAlarmClockOverride: ((AlarmManager.AlarmClockInfo, PendingIntent) -> Unit)? = null

    fun schedule(
        occurrence: OccurrenceEntity,
        task: TaskEntity,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ) {
        if (!Permissions.notificationsGranted(context)) {
            // Nothing to deliver; don't keep a silent wake-up chain alive. App start/resume
            // and the daily worker re-arm after notifications are enabled.
            cancel(occurrence.id)
            return
        }
        val next = ReminderSchedule.nextAlarmMillis(alarmState(occurrence, task), nowMillis, zone)
        if (next == null) {
            cancel(occurrence.id)
        } else {
            scheduleAt(occurrence.id, next)
        }
    }

    fun scheduleAt(occurrenceId: Long, triggerAtMillis: Long) {
        val manager = alarmManager ?: return
        val pending = pendingIntent(occurrenceId, PendingIntent.FLAG_UPDATE_CURRENT)
        val exactAllowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.canScheduleExactAlarms()
        } else {
            true
        }
        if (!exactAllowed) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            return
        }
        // setAlarmClock is exact, Doze-exempt and, unlike setExactAndAllowWhileIdle, permits a
        // background foreground-service start so the alert service can ring. If it is unavailable,
        // fall back to the plain exact form; only then give up exactness.
        val clockInfo = AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent(occurrenceId))
        try {
            val override = setAlarmClockOverride
            if (override != null) {
                override(clockInfo, pending)
            } else {
                manager.setAlarmClock(clockInfo, pending)
            }
        } catch (e: SecurityException) {
            fallBackToExact(manager, triggerAtMillis, pending)
        } catch (e: Exception) {
            // A non-security runtime failure (e.g. the alarm clock form is unavailable) must
            // degrade along the exact -> inexact ladder, never crash the scheduler.
            fallBackToExact(manager, triggerAtMillis, pending)
        }
    }

    private fun fallBackToExact(
        manager: AlarmManager,
        triggerAtMillis: Long,
        pending: PendingIntent,
    ) {
        try {
            manager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pending,
            )
        } catch (e: Exception) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        }
    }

    fun cancel(occurrenceId: Long) {
        val manager = alarmManager ?: return
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode(occurrenceId),
            fireIntent(occurrenceId),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        manager.cancel(pending)
        pending.cancel()
    }

    private fun pendingIntent(occurrenceId: Long, flag: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode(occurrenceId),
            fireIntent(occurrenceId),
            flag or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun showIntent(occurrenceId: Long): PendingIntent =
        PendingIntent.getActivity(
            context,
            showIntentRequestCode(occurrenceId),
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun fireIntent(occurrenceId: Long): Intent =
        Intent(context, AlarmReceiver::class.java)
            .setAction(AlarmReceiver.ACTION_FIRE)
            .putExtra(Notifications.EXTRA_OCCURRENCE_ID, occurrenceId)

    companion object {
        // Positive 31-bit mask keeps the request code a valid non-negative Int and the
        // AlarmReceiver broadcast space separate from notification-action request codes.
        private const val REQUEST_CODE_MASK = 0x7FFFFFFFL

        fun requestCode(occurrenceId: Long): Int = (occurrenceId and REQUEST_CODE_MASK).toInt()

        // The alarm-clock show intent shares MainActivity's PendingIntent space with the packed
        // notification content codes ((id << 3) | slot, review code 8). Bit 27 sits above every
        // packed notification code, so the two families can never collide.
        private const val SHOW_INTENT_HIGH_BIT = 1 shl 27
        private const val SHOW_INTENT_ID_MASK = 0x07FFFFFFL

        fun showIntentRequestCode(occurrenceId: Long): Int =
            SHOW_INTENT_HIGH_BIT or (occurrenceId and SHOW_INTENT_ID_MASK).toInt()

        fun alarmState(occurrence: OccurrenceEntity, task: TaskEntity): ReminderAlarmState =
            ReminderAlarmState(
                pending = occurrence.status == OccurrenceStatus.PENDING,
                recurring = task.scheduleType == ScheduleType.RECURRING,
                repeatUntilDone = task.nagPolicy == NagPolicy.REPEAT_UNTIL_DONE,
                occurrenceDate = occurrence.occurrenceDate,
                scheduledAtMillis = occurrence.scheduledAt,
                lastNotifiedAtMillis = occurrence.lastNotifiedAt,
                snoozedUntilMillis = occurrence.snoozedUntil,
                repeatCount = occurrence.repeatCount,
                repeatIntervalMinutes = task.repeatIntervalMinutes,
                quietHoursStart = task.quietHoursStart,
                quietHoursEnd = task.quietHoursEnd,
                repeatStopTime = task.repeatStopTime,
                maxRepeats = task.maxRepeats,
            )
    }
}
