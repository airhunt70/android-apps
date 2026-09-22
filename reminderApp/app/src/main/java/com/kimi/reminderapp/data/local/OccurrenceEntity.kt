package com.kimi.reminderapp.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate

enum class OccurrenceStatus { PENDING, TAKEN, SKIPPED, EXPIRED }

@Entity(
    tableName = "occurrences",
    foreignKeys = [
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["taskId", "occurrenceDate"], unique = true),
        Index(value = ["taskId"]),
    ],
)
data class OccurrenceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val occurrenceDate: LocalDate? = null,
    val scheduledAt: Long? = null,
    val status: OccurrenceStatus = OccurrenceStatus.PENDING,
    val completedAt: Long? = null,
    val snoozedUntil: Long? = null,
    val lastNotifiedAt: Long? = null,
    val repeatCount: Int = 0,
    val createdAt: Long,
)
