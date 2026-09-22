package com.kimi.reminderapp.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import com.kimi.reminderapp.R
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceDao
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.domain.ReminderSchedule
import com.kimi.reminderapp.scheduling.AlarmScheduler
import com.kimi.reminderapp.scheduling.CompletionCoordinator
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class NotificationActionReceiver(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BroadcastReceiver() {
    @VisibleForTesting
    internal var lastJob: Job? = null
        private set

    @VisibleForTesting
    internal var occurrenceDaoOverride: OccurrenceDao? = null

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val occurrenceId = intent.getLongExtra(Notifications.EXTRA_OCCURRENCE_ID, -1L)
        if (occurrenceId <= 0) return
        val pendingResult = goAsync()
        lastJob = CoroutineScope(ioDispatcher).launch {
            try {
                handle(context, action, occurrenceId)
            } catch (e: Exception) {
                Log.e(TAG, "Notification action $action failed for occurrence $occurrenceId", e)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    private suspend fun handle(context: Context, action: String, occurrenceId: Long) {
        if (action == UndoScheduler.ACTION_UNDO_TIMEOUT) {
            // The prompt is a single shared slot; only this occurrence's timeout may clear it.
            if (Notifications.undoOwner(context) == occurrenceId) {
                Notifications.cancelUndo(context)
            }
            return
        }
        val db = AppDatabase.get(context)
        val occurrenceDao = occurrenceDaoOverride ?: db.occurrenceDao()
        val occurrence = occurrenceDao.getById(occurrenceId) ?: return
        val coordinator = CompletionCoordinator(context)
        when (action) {
            Notifications.ACTION_TAKEN, Notifications.ACTION_SKIP -> {
                if (occurrence.status != OccurrenceStatus.PENDING) return
                val status = if (action == Notifications.ACTION_TAKEN) {
                    OccurrenceStatus.TAKEN
                } else {
                    OccurrenceStatus.SKIPPED
                }
                coordinator.completeOccurrence(occurrenceId, status)
            }

            Notifications.ACTION_UNDO -> {
                if (!coordinator.undoOccurrence(occurrenceId)) {
                    if (Notifications.undoOwner(context) == occurrenceId) {
                        Notifications.cancelUndo(context)
                    }
                    // Toast must be shown from a Looper thread; handle() runs on IO.
                    Handler(Looper.getMainLooper()).post {
                        runCatching {
                            Toast.makeText(
                                context,
                                context.getString(R.string.snackbar_undo_expired),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                }
            }

            Notifications.ACTION_SNOOZE -> {
                if (occurrence.status != OccurrenceStatus.PENDING) return
                val task = db.taskDao().getById(occurrence.taskId) ?: return
                val zone = ZoneId.systemDefault()
                val now = System.currentTimeMillis()
                val target = ReminderSchedule.snoozeTarget(
                    AlarmScheduler.alarmState(occurrence, task),
                    now,
                    zone,
                )
                if (target == null) {
                    // Window already closed; stop the chain and surface it in the daily review.
                    ReminderAlertService.stop(context)
                    Notifications.cancel(context, occurrenceId)
                    AlarmScheduler(context).cancel(occurrenceId)
                    return
                }
                val updated = occurrenceDao.setSnoozedUntilIfPending(occurrenceId, target)
                if (updated == 0) return
                // Snooze must not re-alert right away: replace the current alert with a silent
                // confirmation (same id) and let the re-armed alarm post the normal reminder.
                ReminderAlertService.stop(context)
                UndoScheduler.cancel(context, occurrenceId)
                Notifications.showSnoozed(context, task, occurrence, target)
                AlarmScheduler(context).scheduleAt(occurrenceId, target)
            }
        }
    }

    private companion object {
        const val TAG = "ReminderAction"
    }
}
