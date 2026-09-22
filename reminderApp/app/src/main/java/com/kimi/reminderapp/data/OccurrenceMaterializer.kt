package com.kimi.reminderapp.data

import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.data.local.TaskEntity
import com.kimi.reminderapp.domain.ReminderSchedule
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

object OccurrenceMaterializer {
    // A corrupt DB (every future date terminal) must not spin forever. 370 days is a full year.
    const val MAX_FORWARD_SEARCH_DAYS = 370L

    suspend fun ensureToday(db: AppDatabase, today: LocalDate, zone: ZoneId) {
        val now = System.currentTimeMillis()
        db.taskDao().getActiveRecurring().forEach { task ->
            if (db.occurrenceDao().getForTaskAndDate(task.id, today) != null) return@forEach
            val time = scheduledTimeOfDay(task, zone)
            db.occurrenceDao().insertIgnore(
                OccurrenceEntity(
                    taskId = task.id,
                    occurrenceDate = today,
                    scheduledAt = ReminderSchedule.localTimeOn(today, time, zone),
                    createdAt = now,
                ),
            )
        }
    }

    /**
     * Re-derives today's pending recurring occurrence from its wall-clock
     * `scheduledTime` in the current zone. Called on clock/timezone changes so a
     * recurring dose keeps its local time after travel or DST.
     */
    suspend fun recomputeToday(db: AppDatabase, today: LocalDate, zone: ZoneId) {
        db.taskDao().getActiveRecurring().forEach { task ->
            val time = task.scheduledTime ?: return@forEach
            val occurrence = db.occurrenceDao().getForTaskAndDate(task.id, today) ?: return@forEach
            if (occurrence.status != OccurrenceStatus.PENDING) return@forEach
            val scheduledAt = ReminderSchedule.localTimeOn(today, time, zone)
            if (occurrence.scheduledAt != scheduledAt) {
                // A timezone/DST shift only moves the absolute instant while the wall-clock dose
                // stays the same, so the notification/repeat state must survive it. An actual
                // schedule edit resets that state where the task is saved.
                db.occurrenceDao().upsert(occurrence.copy(scheduledAt = scheduledAt))
            }
        }
    }

    /**
     * Guarantees a pending occurrence for the next due date at or after today for every
     * active recurring task. Dates that already carry a terminal occurrence (for example an
     * early Taken) are skipped so the chain never stalls; an existing pending occurrence is
     * only re-timed, never duplicated (the UNIQUE (taskId, occurrenceDate) index and
     * `insertIgnore` make this idempotent).
     */
    suspend fun ensureNext(db: AppDatabase, nowMillis: Long, zone: ZoneId) {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        db.taskDao().getActiveRecurring().forEach { task ->
            val time = scheduledTimeOfDay(task, zone)
            val start = ReminderSchedule.nextOccurrenceDate(today, time, nowMillis, zone)
            for (offset in 0L..MAX_FORWARD_SEARCH_DAYS) {
                val date = start.plusDays(offset)
                val scheduledAt = ReminderSchedule.localTimeOn(date, time, zone)
                val existing = db.occurrenceDao().getForTaskAndDate(task.id, date)
                if (existing == null) {
                    db.occurrenceDao().insertIgnore(
                        OccurrenceEntity(
                            taskId = task.id,
                            occurrenceDate = date,
                            scheduledAt = scheduledAt,
                            createdAt = nowMillis,
                        ),
                    )
                    return@forEach
                }
                if (existing.status == OccurrenceStatus.PENDING) {
                    if (existing.scheduledAt != scheduledAt) {
                        db.occurrenceDao().upsert(
                            existing.copy(
                                scheduledAt = scheduledAt,
                                lastNotifiedAt = null,
                                snoozedUntil = null,
                                repeatCount = 0,
                            ),
                        )
                    }
                    return@forEach
                }
            }
        }
    }

    private fun scheduledTimeOfDay(task: TaskEntity, zone: ZoneId): LocalTime =
        task.scheduledTime
            ?: task.dueAt?.let { ReminderSchedule.localTimeOf(it, zone) }
            ?: ReminderSchedule.localTimeOf(task.createdAt, zone)
}
