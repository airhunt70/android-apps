package com.kimi.reminderapp

import android.content.Context
import androidx.room.migration.Migration
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.ListKind
import com.kimi.reminderapp.data.local.NagPolicy
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.data.local.ScheduleType
import com.kimi.reminderapp.data.local.TaskEntity
import java.time.LocalDate
import java.time.LocalTime

/**
 * Reaches the app's private v2->v3 migration without widening its visibility in production. The
 * migration is a private static field emitted by the companion object, so it is looked up by name.
 */
internal fun migration1To2(): Migration {
    val field = AppDatabase::class.java.getDeclaredField("MIGRATION_1_2")
    field.isAccessible = true
    return field.get(null) as Migration
}

internal fun migration2To3(): Migration {
    val field = AppDatabase::class.java.getDeclaredField("MIGRATION_2_3")
    field.isAccessible = true
    return field.get(null) as Migration
}

/**
 * Closes and drops the process-wide [AppDatabase] singleton so receiver tests, which go through
 * the production `AppDatabase.get(context)`, start from an empty database.
 */
internal fun resetAppDatabase(context: Context) {
    val field = AppDatabase::class.java.getDeclaredField("instance")
    field.isAccessible = true
    (field.get(null) as AppDatabase?)?.close()
    field.set(null, null)
    context.deleteDatabase("reminderapp.db")
}

internal fun recurringTask(
    id: Long = 0,
    title: String = "Daily",
    scheduledTime: LocalTime? = LocalTime.of(8, 0),
    archived: Boolean = false,
    createdAt: Long = 0,
    repeatStopTime: LocalTime? = null,
    quietHoursStart: LocalTime = LocalTime.of(22, 0),
    quietHoursEnd: LocalTime = LocalTime.of(7, 0),
    maxRepeats: Int? = null,
): TaskEntity = TaskEntity(
    id = id,
    title = title,
    listKind = ListKind.DAILY,
    scheduleType = ScheduleType.RECURRING,
    recurrence = "daily",
    scheduledTime = scheduledTime,
    nagPolicy = NagPolicy.REPEAT_UNTIL_DONE,
    quietHoursStart = quietHoursStart,
    quietHoursEnd = quietHoursEnd,
    repeatStopTime = repeatStopTime,
    maxRepeats = maxRepeats,
    createdAt = createdAt,
    archived = archived,
)

internal fun todoTask(
    id: Long = 0,
    title: String = "To do",
    dueAt: Long? = null,
    softDueAt: Long? = null,
    archived: Boolean = false,
    createdAt: Long = 0,
): TaskEntity = TaskEntity(
    id = id,
    title = title,
    listKind = ListKind.TODO,
    scheduleType = ScheduleType.ONE_SHOT,
    dueAt = dueAt,
    softDueAt = softDueAt,
    nagPolicy = if (dueAt != null) NagPolicy.ON_DUE else NagPolicy.NONE,
    createdAt = createdAt,
    archived = archived,
)

internal fun occurrence(
    taskId: Long = 0L,
    occurrenceDate: LocalDate? = null,
    scheduledAt: Long? = null,
    status: OccurrenceStatus = OccurrenceStatus.PENDING,
    completedAt: Long? = null,
    snoozedUntil: Long? = null,
    lastNotifiedAt: Long? = null,
    repeatCount: Int = 0,
    createdAt: Long = 0,
): OccurrenceEntity = OccurrenceEntity(
    taskId = taskId,
    occurrenceDate = occurrenceDate,
    scheduledAt = scheduledAt,
    status = status,
    completedAt = completedAt,
    snoozedUntil = snoozedUntil,
    lastNotifiedAt = lastNotifiedAt,
    repeatCount = repeatCount,
    createdAt = createdAt,
)
