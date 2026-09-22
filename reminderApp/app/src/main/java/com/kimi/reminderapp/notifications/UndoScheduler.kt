package com.kimi.reminderapp.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.kimi.reminderapp.scheduling.AlarmScheduler

/**
 * Arms the one-shot timeout that finalizes an undo window. The timeout is a plain (non-exact)
 * alarm: it only cancels a low-importance prompt, so a small delay is harmless.
 */
object UndoScheduler {
    const val ACTION_UNDO_TIMEOUT = "com.kimi.reminderapp.action.UNDO_TIMEOUT"

    fun arm(context: Context, occurrenceId: Long, triggerAtMillis: Long) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = pendingIntent(context, occurrenceId, PendingIntent.FLAG_UPDATE_CURRENT)
            ?: return
        manager.set(AlarmManager.RTC, triggerAtMillis, pending)
    }

    fun cancel(context: Context, occurrenceId: Long) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = pendingIntent(context, occurrenceId, PendingIntent.FLAG_NO_CREATE) ?: return
        manager.cancel(pending)
        pending.cancel()
    }

    private fun pendingIntent(context: Context, occurrenceId: Long, flag: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            AlarmScheduler.requestCode(occurrenceId),
            Intent(context, NotificationActionReceiver::class.java)
                .setAction(ACTION_UNDO_TIMEOUT)
                .putExtra(Notifications.EXTRA_OCCURRENCE_ID, occurrenceId),
            flag or PendingIntent.FLAG_IMMUTABLE,
        )
}
