package com.kimi.reminderapp.scheduling

import android.content.Context
import com.kimi.reminderapp.data.ReminderRepository
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.notifications.Notifications
import com.kimi.reminderapp.notifications.ReminderAlertService
import com.kimi.reminderapp.notifications.UndoScheduler

/**
 * Owns the terminal-transition side effects: mark the occurrence terminal, cancel its alarm and
 * notification, then re-arm the rest of the chain. Living in `scheduling` keeps the `data` layer
 * free of upward dependencies on alarms and notifications while completion stays centralized.
 */
class CompletionCoordinator(
    private val context: Context,
    private val repository: ReminderRepository = ReminderRepository(AppDatabase.get(context)),
) {
    suspend fun completeOccurrence(
        id: Long,
        status: OccurrenceStatus,
        completedAt: Long = System.currentTimeMillis(),
    ) {
        val affected = repository.markTerminal(id, status, completedAt)
        AlarmScheduler(context).cancel(id)
        ReminderAlertService.stop(context)
        Notifications.cancel(context, id)
        UndoScheduler.cancel(context, id)
        if (affected > 0 && (status == OccurrenceStatus.TAKEN || status == OccurrenceStatus.SKIPPED)) {
            offerUndo(id, completedAt)
        }
        ReminderScheduler.ensureNextAndRearm(context)
    }

    /**
     * Reverts a Taken/Skip made inside the undo window and re-arms the occurrence. Returns whether
     * anything was reverted (false for EXPIRED rows or a window that has already closed).
     */
    suspend fun undoOccurrence(
        id: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        val affected = repository.revertTerminal(id, nowMillis - Notifications.UNDO_WINDOW_MILLIS)
        if (affected == 0) return false
        UndoScheduler.cancel(context, id)
        Notifications.cancelUndo(context)
        ReminderScheduler.ensureNextAndRearm(context)
        return true
    }

    suspend fun completeOpenOccurrence(
        taskId: Long,
        status: OccurrenceStatus = OccurrenceStatus.TAKEN,
        completedAt: Long = System.currentTimeMillis(),
    ): Long? {
        val occurrence = repository.getOpenOneShotForTask(taskId) ?: return null
        completeOccurrence(occurrence.id, status, completedAt)
        return occurrence.id
    }

    private suspend fun offerUndo(id: Long, completedAt: Long) {
        val occurrence = repository.getOccurrence(id) ?: return
        val task = repository.getTask(occurrence.taskId) ?: return
        if (task.archived) {
            Notifications.cancelUndo(context)
            UndoScheduler.cancel(context, id)
            return
        }
        // A new completion takes over the single Undo slot: drop the previous occurrence's
        // timeout so it can never clear this prompt, then post and arm this one.
        val previousOwner = Notifications.undoOwner(context)
        if (previousOwner != null && previousOwner != id) {
            UndoScheduler.cancel(context, previousOwner)
        }
        Notifications.showUndo(context, task, occurrence)
        UndoScheduler.arm(context, id, completedAt + Notifications.UNDO_WINDOW_MILLIS)
    }

    /**
     * Terminal cleanup for a deleted task: expire every pending occurrence, cancel its alarm and
     * notification, then archive the task.
     */
    suspend fun expireTask(taskId: Long, completedAt: Long = System.currentTimeMillis()) {
        val pending = repository.getPendingForTask(taskId)
        repository.expirePendingForTask(taskId, completedAt)
        pending.forEach { occurrence ->
            AlarmScheduler(context).cancel(occurrence.id)
            Notifications.cancel(context, occurrence.id)
        }
        repository.archiveTask(taskId)
    }
}
