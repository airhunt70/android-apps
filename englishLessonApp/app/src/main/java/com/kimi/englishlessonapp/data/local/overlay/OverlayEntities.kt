package com.kimi.englishlessonapp.data.local.overlay

import androidx.room.Entity
import java.time.Instant

enum class LessonStatus { NOT_STARTED, IN_PROGRESS, DONE }

/**
 * Lesson progress overlay. No foreign keys into content, so re-import never deletes it.
 */
@Entity(tableName = "lesson_progress", primaryKeys = ["packId", "lessonKey"])
data class LessonProgress(
    val packId: String,
    val lessonKey: String,
    val status: LessonStatus,
    val completedAt: Instant?,
    val lastViewedAt: Instant?,
)

/** Free-text lesson note overlay. No foreign keys into content. */
@Entity(tableName = "lesson_notes", primaryKeys = ["packId", "lessonKey"])
data class LessonNote(
    val packId: String,
    val lessonKey: String,
    val body: String,
    val updatedAt: Instant,
)

/** Convenience: a progress row that does not exist yet reads as not started. */
fun LessonProgress?.orNotStarted(packId: String, lessonKey: String): LessonProgress =
    this ?: LessonProgress(packId, lessonKey, LessonStatus.NOT_STARTED, null, null)

/** Stable `packId/lessonKey` identity used to match a progress row to its lesson. */
fun lessonProgressKey(packId: String, lessonKey: String): String = "$packId/$lessonKey"
