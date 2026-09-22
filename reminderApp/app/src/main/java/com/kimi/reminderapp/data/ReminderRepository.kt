package com.kimi.reminderapp.data

import androidx.room.withTransaction
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.MissedDoseRow
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.data.local.TaskEntity
import com.kimi.reminderapp.data.local.TodoCompletionRow
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/**
 * Outcome of an editor save. [expiredOccurrenceIds] are occurrences that were expired because
 * the task changed shape (for example Daily <-> To Do); callers must cancel their alarms and
 * notifications once the transaction has committed.
 */
data class SaveOutcome(
    val task: TaskEntity,
    val occurrence: OccurrenceEntity?,
    val expiredOccurrenceIds: List<Long>,
)

/**
 * Data-only access to tasks and occurrences. Alarm / notification side effects live in
 * `scheduling.CompletionCoordinator` so this layer never depends upward on scheduling or
 * notifications.
 */
class ReminderRepository(private val db: AppDatabase) {
    private val taskDao = db.taskDao()
    private val occurrenceDao = db.occurrenceDao()

    fun observeDailyTasks(): Flow<List<TaskEntity>> = taskDao.observeDaily()

    fun observeTodoTasks(): Flow<List<TaskEntity>> = taskDao.observeTodo()

    fun observeOccurrences(date: LocalDate): Flow<List<OccurrenceEntity>> =
        occurrenceDao.observeForDate(date)

    fun observeTodoCompletion(): Flow<List<TodoCompletionRow>> =
        occurrenceDao.observeTodoCompletion()

    fun observeMissedDoses(today: LocalDate): Flow<List<MissedDoseRow>> =
        occurrenceDao.observeMissedDoses(today)

    suspend fun getTask(id: Long): TaskEntity? = taskDao.getById(id)

    suspend fun getOccurrence(id: Long): OccurrenceEntity? = occurrenceDao.getById(id)

    suspend fun markTerminal(
        id: Long,
        status: OccurrenceStatus,
        completedAt: Long,
    ) = occurrenceDao.markTerminal(id, status, completedAt)

    suspend fun revertTerminal(id: Long, sinceMillis: Long): Int =
        occurrenceDao.revertTerminal(id, sinceMillis)

    suspend fun getOpenOneShotForTask(taskId: Long): OccurrenceEntity? =
        occurrenceDao.getOpenOneShotForTask(taskId)

    suspend fun getPendingForTask(taskId: Long): List<OccurrenceEntity> =
        occurrenceDao.getPendingForTask(taskId)

    suspend fun expirePendingForTask(taskId: Long, completedAt: Long) =
        occurrenceDao.expirePendingForTask(taskId, completedAt)

    suspend fun archiveTask(taskId: Long) = taskDao.archive(taskId)

    /**
     * Persists a recurring task and today's occurrence atomically. When the task kind changed
     * (Daily <-> To Do), every pending occurrence of the task is expired first so no
     * orphaned occurrence or armed alarm survives the switch. The occurrence is returned so
     * the caller can arm its alarm only after the transaction commits.
     */
    suspend fun saveDaily(
        task: TaskEntity,
        today: LocalDate,
        scheduledAt: Long,
        now: Long,
    ): SaveOutcome = db.withTransaction {
        val previous = task.id.takeIf { it != 0L }?.let { taskDao.getById(it) }
        val kindChanged = previous != null && previous.listKind != task.listKind
        val savedTask = persistTask(task)
        val expired = if (kindChanged) expirePendingLocked(savedTask.id, now) else emptyList()
        val occurrence = ensureOccurrenceForDateLocked(savedTask.id, today, scheduledAt, now)
        SaveOutcome(savedTask, occurrence, expired)
    }

    /**
     * Persists a one-shot To Do and its open occurrence atomically. A completed To Do is only
     * reopened when its due/soft-due schedule actually changed; otherwise no hidden PENDING
     * occurrence is created. A kind switch expires and replaces the old occurrence shape.
     */
    suspend fun saveTodo(
        task: TaskEntity,
        now: Long,
    ): SaveOutcome = db.withTransaction {
        val previous = task.id.takeIf { it != 0L }?.let { taskDao.getById(it) }
        val kindChanged = previous != null && previous.listKind != task.listKind
        val scheduleChanged = previous != null &&
            (previous.dueAt != task.dueAt || previous.softDueAt != task.softDueAt)
        val savedTask = persistTask(task)
        val expired = if (kindChanged) expirePendingLocked(savedTask.id, now) else emptyList()
        val occurrence = if (kindChanged) {
            insertFreshOpenOccurrenceLocked(savedTask.id, scheduledAt = task.dueAt, now)
        } else {
            ensureOpenOccurrenceLocked(savedTask.id, task.dueAt, now, scheduleChanged)
        }
        SaveOutcome(savedTask, occurrence, expired)
    }

    private suspend fun persistTask(task: TaskEntity): TaskEntity {
        val insertedId = taskDao.upsert(task)
        return task.copy(id = task.id.takeIf { it != 0L } ?: insertedId)
    }

    private suspend fun expirePendingLocked(taskId: Long, now: Long): List<Long> {
        val pending = occurrenceDao.getPendingForTask(taskId)
        if (pending.isEmpty()) return emptyList()
        occurrenceDao.expirePendingForTask(taskId, now)
        return pending.map { it.id }
    }

    private suspend fun ensureOccurrenceForDateLocked(
        taskId: Long,
        date: LocalDate,
        scheduledAt: Long,
        now: Long,
    ): OccurrenceEntity {
        val existing = occurrenceDao.getForTaskAndDate(taskId, date)
        val entity = if (existing != null) {
            if (existing.scheduledAt != scheduledAt) {
                existing.copy(
                    scheduledAt = scheduledAt,
                    lastNotifiedAt = null,
                    snoozedUntil = null,
                    repeatCount = 0,
                )
            } else {
                existing
            }
        } else {
            OccurrenceEntity(
                taskId = taskId,
                occurrenceDate = date,
                scheduledAt = scheduledAt,
                createdAt = now,
            )
        }
        return entity.persist()
    }

    private suspend fun ensureOpenOccurrenceLocked(
        taskId: Long,
        scheduledAt: Long?,
        now: Long,
        scheduleChanged: Boolean,
    ): OccurrenceEntity? {
        val open = occurrenceDao.getOpenOneShotForTask(taskId)
        if (open != null) {
            val entity = if (open.scheduledAt != scheduledAt) {
                open.copy(
                    scheduledAt = scheduledAt,
                    lastNotifiedAt = null,
                    snoozedUntil = null,
                    repeatCount = 0,
                )
            } else {
                open
            }
            return entity.persist()
        }
        val latest = occurrenceDao.getLatestOneShotForTask(taskId)
        if (latest != null && latest.status != OccurrenceStatus.PENDING) {
            if (!scheduleChanged) return null
            return latest.reopenAsOneShot(scheduledAt).persist()
        }
        return OccurrenceEntity(
            taskId = taskId,
            occurrenceDate = null,
            scheduledAt = scheduledAt,
            createdAt = now,
        ).persist()
    }

    private suspend fun insertFreshOpenOccurrenceLocked(
        taskId: Long,
        scheduledAt: Long?,
        now: Long,
    ): OccurrenceEntity = OccurrenceEntity(
        taskId = taskId,
        occurrenceDate = null,
        scheduledAt = scheduledAt,
        createdAt = now,
    ).persist()

    private suspend fun OccurrenceEntity.persist(): OccurrenceEntity {
        val insertedId = occurrenceDao.upsert(this)
        return if (id != 0L) this else copy(id = insertedId)
    }
}
