package com.kimi.reminderapp.scheduling

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceDao
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.data.local.TaskEntity
import com.kimi.reminderapp.domain.DayBoundary
import com.kimi.reminderapp.domain.ReminderSchedule
import com.kimi.reminderapp.notifications.NotificationChannels
import com.kimi.reminderapp.notifications.Notifications
import com.kimi.reminderapp.notifications.ReminderAlertService
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class AlarmReceiver(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BroadcastReceiver() {
    @VisibleForTesting
    internal var lastJob: Job? = null
        private set

    @VisibleForTesting
    internal var occurrenceDaoOverride: OccurrenceDao? = null

    @VisibleForTesting
    internal var startAlertService: (Context, Long) -> Boolean = { context, occurrenceId ->
        ContextCompat.startForegroundService(
            context,
            ReminderAlertService.startIntent(context, occurrenceId),
        )
        true
    }

    override fun onReceive(context: Context, intent: Intent) {
        val occurrenceId = intent.getLongExtra(Notifications.EXTRA_OCCURRENCE_ID, -1L)
        if (occurrenceId <= 0) return
        val pendingResult = goAsync()
        lastJob = CoroutineScope(ioDispatcher).launch {
            try {
                handle(context, occurrenceId)
            } catch (e: Exception) {
                Log.e(TAG, "Alarm fire failed for occurrence $occurrenceId", e)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    private suspend fun handle(context: Context, occurrenceId: Long) {
        val db = AppDatabase.get(context)
        val occurrenceDao = occurrenceDaoOverride ?: db.occurrenceDao()
        val occurrence = occurrenceDao.getById(occurrenceId) ?: return
        val task = db.taskDao().getById(occurrence.taskId) ?: return
        if (occurrence.status != OccurrenceStatus.PENDING || task.archived) {
            Notifications.cancel(context, occurrenceId)
            AlarmScheduler(context).cancel(occurrenceId)
            return
        }
        if (!Permissions.notificationsGranted(context)) {
            // No notification can be delivered, so stop the chain instead of waking silently.
            // App start/resume and the daily worker re-arm once notifications are enabled.
            AlarmScheduler(context).cancel(occurrenceId)
            return
        }
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val state = AlarmScheduler.alarmState(occurrence, task)
        if (!ReminderSchedule.shouldNotifyOnFire(state, now, zone)) {
            // A Doze-delayed fire landed past the end-of-day cutoff, or a repeat landed in
            // quiet hours: suppress rather than waking the user late. The window is closed, so
            // advance the chain here instead of waiting for the app to be opened; otherwise the
            // next day's first alarm is never materialized or armed.
            Notifications.cancel(context, occurrenceId)
            AlarmScheduler(context).cancel(occurrenceId)
            if (ReminderSchedule.shouldAdvanceChainAfterFire(state, now, zone)) {
                expireClosedOccurrence(db, occurrence, now, zone)
                ReminderScheduler.ensureNextAndRearm(context)
            }
            return
        }
        val updated = occurrenceDao.markNotifiedIfPending(occurrenceId, now)
        if (updated == 0) {
            Notifications.cancel(context, occurrenceId)
            AlarmScheduler(context).cancel(occurrenceId)
            ReminderScheduler.ensureNextAndRearm(context)
            return
        }
        val notified = occurrenceDao.getById(occurrenceId)
            ?: occurrence.copy(lastNotifiedAt = now, snoozedUntil = null)
        deliverAlert(context, task, notified)
        AlarmScheduler(context).schedule(notified, task, now, zone)
        ReminderScheduler.ensureNextAndRearm(context)
    }

    /**
     * Starts the ringing foreground service when exact alarms are available (their exact-alarm
     * broadcast permits the background service start) and the FGS channel is not blocked; otherwise
     * posts the notification-only degraded alert. A failed service start never crashes the fire.
     */
    private fun deliverAlert(
        context: Context,
        task: TaskEntity,
        occurrence: OccurrenceEntity,
    ) {
        val useForegroundService = Permissions.canScheduleExactAlarms(context) &&
            NotificationChannels.isEnabled(context, NotificationChannels.REMINDER_ALARM_FGS)
        val started = useForegroundService &&
            runCatching { startAlertService(context, occurrence.id) }.getOrDefault(false)
        if (!started) {
            Notifications.showReminder(context, task, occurrence)
        }
    }

    private suspend fun expireClosedOccurrence(
        db: AppDatabase,
        occurrence: OccurrenceEntity,
        now: Long,
        zone: ZoneId,
    ) {
        // A past local day that was never acted on rolls over to EXPIRED (SPEC state machine);
        // a same-day occurrence stopped by quiet hours or the cutoff stays PENDING so the next
        // daily review still surfaces it.
        val today = DayBoundary.today(zone)
        if (ReminderSchedule.shouldExpireClosedOccurrence(occurrence.occurrenceDate, today)) {
            db.occurrenceDao().markTerminal(occurrence.id, OccurrenceStatus.EXPIRED, now)
        }
    }

    companion object {
        const val ACTION_FIRE = "com.kimi.reminderapp.action.FIRE"
        private const val TAG = "ReminderAlarm"
    }
}
