package com.kimi.reminderapp.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalTime

enum class ListKind { DAILY, TODO }

enum class ScheduleType { RECURRING, ONE_SHOT }

enum class NagPolicy { NONE, ON_DUE, REPEAT_UNTIL_DONE }

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String? = null,
    val listKind: ListKind,
    val scheduleType: ScheduleType,
    val recurrence: String? = null,
    val dueAt: Long? = null,
    val softDueAt: Long? = null,
    val scheduledTime: LocalTime? = null,
    val nagPolicy: NagPolicy,
    val repeatIntervalMinutes: Int = 120,
    val quietHoursStart: LocalTime = LocalTime.of(22, 0),
    val quietHoursEnd: LocalTime = LocalTime.of(7, 0),
    val repeatStopTime: LocalTime? = null,
    val maxRepeats: Int? = null,
    val createdAt: Long,
    val archived: Boolean = false,
)
