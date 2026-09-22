package com.kimi.reminderapp.data

import androidx.room.withTransaction
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.ListKind
import com.kimi.reminderapp.data.local.NagPolicy
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.data.local.ScheduleType
import com.kimi.reminderapp.data.local.TaskEntity
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

object DemoSeed {
    suspend fun seedIfEmpty(db: AppDatabase) {
        db.withTransaction {
            if (db.taskDao().count() > 0) return@withTransaction

            val now = System.currentTimeMillis()
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)

            seedDaily(db, today, zone, now)
            seedTodo(db, now)
        }
    }

    private suspend fun seedDaily(
        db: AppDatabase,
        today: LocalDate,
        zone: ZoneId,
        createdAt: Long,
    ) {
        val specs = listOf(
            DailySpec("[Demo] Vitamin D", LocalTime.of(8, 0), taken = true),
            DailySpec("[Demo] Blood pressure med", LocalTime.of(9, 0), taken = false),
            DailySpec("[Demo] Magnesium", LocalTime.of(21, 0), taken = false),
        )
        specs.forEach { spec ->
            val taskId = db.taskDao().upsert(
                TaskEntity(
                    title = spec.title,
                    listKind = ListKind.DAILY,
                    scheduleType = ScheduleType.RECURRING,
                    recurrence = "daily",
                    scheduledTime = spec.time,
                    nagPolicy = NagPolicy.REPEAT_UNTIL_DONE,
                    repeatIntervalMinutes = 120,
                    createdAt = createdAt,
                ),
            )
            val scheduledAt = today.atTime(spec.time).atZone(zone).toInstant().toEpochMilli()
            db.occurrenceDao().upsert(
                OccurrenceEntity(
                    taskId = taskId,
                    occurrenceDate = today,
                    scheduledAt = scheduledAt,
                    status = if (spec.taken) OccurrenceStatus.TAKEN else OccurrenceStatus.PENDING,
                    completedAt = if (spec.taken) scheduledAt + Duration.ofMinutes(20).toMillis() else null,
                    createdAt = createdAt,
                ),
            )
        }
    }

    private suspend fun seedTodo(db: AppDatabase, createdAt: Long) {
        val tasks = listOf(
            TaskEntity(
                title = "[Demo] Refill prescription",
                listKind = ListKind.TODO,
                scheduleType = ScheduleType.ONE_SHOT,
                nagPolicy = NagPolicy.ON_DUE,
                dueAt = createdAt + Duration.ofHours(2).toMillis(),
                createdAt = createdAt,
            ),
            TaskEntity(
                title = "[Demo] Book dentist appointment",
                listKind = ListKind.TODO,
                scheduleType = ScheduleType.ONE_SHOT,
                nagPolicy = NagPolicy.ON_DUE,
                softDueAt = createdAt + Duration.ofDays(3).toMillis(),
                createdAt = createdAt,
            ),
            TaskEntity(
                title = "[Demo] Update emergency contacts",
                listKind = ListKind.TODO,
                scheduleType = ScheduleType.ONE_SHOT,
                nagPolicy = NagPolicy.NONE,
                createdAt = createdAt,
            ),
        )
        tasks.forEach { task ->
            val taskId = db.taskDao().upsert(task)
            db.occurrenceDao().upsert(
                OccurrenceEntity(
                    taskId = taskId,
                    occurrenceDate = null,
                    scheduledAt = task.dueAt,
                    status = OccurrenceStatus.PENDING,
                    createdAt = createdAt,
                ),
            )
        }
    }

    private data class DailySpec(val title: String, val time: LocalTime, val taken: Boolean)
}
