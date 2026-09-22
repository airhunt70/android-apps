package com.kimi.reminderapp.scheduling

import android.content.Context
import androidx.room.withTransaction
import com.kimi.reminderapp.data.OccurrenceMaterializer
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.domain.DayBoundary
import com.kimi.reminderapp.notifications.Notifications
import java.time.ZoneId

object ReminderScheduler {
    /**
     * Single idempotent entry point that re-derives today's recurring occurrence in the
     * current zone, materializes today's occurrence, guarantees the next due occurrence
     * across a day boundary, and re-arms every pending occurrence. Safe to call on app
     * start, resume, boot/time changes, alarm fire and terminal actions.
     */
    suspend fun ensureNextAndRearm(context: Context) {
        val db = AppDatabase.get(context)
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = DayBoundary.today(zone)
        val staleIds = mutableListOf<Long>()
        db.withTransaction {
            // Expire stale past-day rows before materializing: an unacknowledged row must not
            // block ensureNext from advancing the cross-day chain. Idempotent, so it is safe on
            // every entry point.
            staleIds += db.occurrenceDao().getStaleDailyIds(today)
            db.occurrenceDao().expireStaleDaily(today, now)
            OccurrenceMaterializer.recomputeToday(db, today, zone)
            OccurrenceMaterializer.ensureToday(db, today, zone)
            OccurrenceMaterializer.ensureNext(db, now, zone)
        }
        // A stale row may still have an unacknowledged notification on screen; clear it so it
        // cannot revive an EXPIRED occurrence. Cancelling is idempotent.
        staleIds.forEach { Notifications.cancel(context, it) }
        rearmPending(context, db, now, zone)
    }

    suspend fun rearmPending(
        context: Context,
        db: AppDatabase = AppDatabase.get(context),
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ) {
        // With notifications off there is nothing to deliver, so leave the chain disarmed.
        // App start/resume and the daily worker call this again once notifications are on.
        if (!Permissions.notificationsGranted(context)) return
        val scheduler = AlarmScheduler(context)
        db.occurrenceDao().getPending().forEach { occurrence ->
            val task = db.taskDao().getById(occurrence.taskId) ?: return@forEach
            if (task.archived) return@forEach
            scheduler.schedule(occurrence, task, nowMillis, zone)
        }
    }
}
