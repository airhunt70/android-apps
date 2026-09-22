package com.kimi.reminderapp.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/**
 * Per-task completion projection for one-shot To Do items. Bounded by the number of To Do tasks
 * rather than the total occurrence history, so the Home screen never loads every occurrence ever.
 */
data class TodoCompletionRow(
    val taskId: Long,
    val hasOpen: Boolean,
    val hasTerminal: Boolean,
)

/** An unresolved dose from a prior local day, surfaced forgivingly on Home. */
data class MissedDoseRow(
    val occurrenceId: Long,
    val taskId: Long,
    val title: String,
    val occurrenceDate: LocalDate,
    val scheduledAt: Long?,
)

@Dao
interface OccurrenceDao {
    @Query(
        "SELECT * FROM occurrences WHERE occurrenceDate = :date " +
            "ORDER BY scheduledAt IS NULL, scheduledAt ASC",
    )
    fun observeForDate(date: LocalDate): Flow<List<OccurrenceEntity>>

    @Query(
        "SELECT o.taskId AS taskId, " +
            "EXISTS(SELECT 1 FROM occurrences p WHERE p.taskId = o.taskId " +
            "AND p.status = 'PENDING') AS hasOpen, " +
            "EXISTS(SELECT 1 FROM occurrences d WHERE d.taskId = o.taskId " +
            "AND d.status IN ('TAKEN', 'SKIPPED')) AS hasTerminal " +
            "FROM occurrences o JOIN tasks t ON t.id = o.taskId " +
            "WHERE t.listKind = 'TODO' AND t.archived = 0 GROUP BY o.taskId",
    )
    fun observeTodoCompletion(): Flow<List<TodoCompletionRow>>

    @Query("SELECT * FROM occurrences WHERE status = 'PENDING' ORDER BY createdAt ASC")
    suspend fun getPending(): List<OccurrenceEntity>

    @Query(
        "SELECT t.title FROM occurrences o JOIN tasks t ON t.id = o.taskId " +
            "WHERE o.occurrenceDate = :date AND o.status = 'PENDING' AND t.archived = 0 " +
            "ORDER BY o.scheduledAt IS NULL, o.scheduledAt ASC LIMIT :limit",
    )
    suspend fun getPendingDailyTitles(date: LocalDate, limit: Int): List<String>

    @Query(
        "SELECT COUNT(*) FROM occurrences o JOIN tasks t ON t.id = o.taskId " +
            "WHERE t.archived = 0 AND t.listKind = 'DAILY' " +
            "AND o.occurrenceDate = :date AND o.status = 'TAKEN'",
    )
    suspend fun countDoneForDate(date: LocalDate): Int

    @Query(
        "SELECT COUNT(*) FROM occurrences o JOIN tasks t ON t.id = o.taskId " +
            "WHERE t.archived = 0 AND t.listKind = 'DAILY' " +
            "AND o.occurrenceDate = :date AND o.status != 'TAKEN'",
    )
    suspend fun countPendingForDate(date: LocalDate): Int

    @Query(
        "SELECT COUNT(*) FROM occurrences WHERE status = 'PENDING' " +
            "AND occurrenceDate IS NOT NULL AND occurrenceDate < :today",
    )
    suspend fun countOverdueDaily(today: LocalDate): Int

    @Query(
        "SELECT o.id AS occurrenceId, o.taskId AS taskId, t.title AS title, " +
            "o.occurrenceDate AS occurrenceDate, o.scheduledAt AS scheduledAt " +
            "FROM occurrences o JOIN tasks t ON t.id = o.taskId " +
            "WHERE t.archived = 0 AND t.listKind = 'DAILY' " +
            "AND o.status IN ('PENDING', 'EXPIRED') " +
            "AND o.occurrenceDate IS NOT NULL AND o.occurrenceDate < :today " +
            "ORDER BY o.occurrenceDate DESC, o.scheduledAt IS NULL, o.scheduledAt ASC",
    )
    fun observeMissedDoses(today: LocalDate): Flow<List<MissedDoseRow>>

    @Query(
        "SELECT COUNT(*) FROM occurrences WHERE status = 'PENDING' " +
            "AND occurrenceDate IS NULL AND scheduledAt IS NOT NULL AND scheduledAt < :now",
    )
    suspend fun countOverdueTodo(now: Long): Int

    @Query("SELECT * FROM occurrences WHERE id = :id")
    suspend fun getById(id: Long): OccurrenceEntity?

    @Query("SELECT * FROM occurrences WHERE taskId = :taskId AND occurrenceDate = :date LIMIT 1")
    suspend fun getForTaskAndDate(taskId: Long, date: LocalDate): OccurrenceEntity?

    /**
     * Latest terminal one-shot row for a To Do. Restricted to `occurrenceDate IS NULL` so a dated
     * row from a prior Daily life can never be picked up and reopened as a To Do.
     */
    @Query(
        "SELECT * FROM occurrences WHERE taskId = :taskId AND occurrenceDate IS NULL " +
            "ORDER BY createdAt DESC LIMIT 1",
    )
    suspend fun getLatestOneShotForTask(taskId: Long): OccurrenceEntity?

    @Query(
        "SELECT * FROM occurrences WHERE taskId = :taskId AND status = 'PENDING' " +
            "AND occurrenceDate IS NULL ORDER BY createdAt ASC LIMIT 1",
    )
    suspend fun getOpenOneShotForTask(taskId: Long): OccurrenceEntity?

    @Query(
        "SELECT * FROM occurrences WHERE taskId = :taskId AND status = 'PENDING' " +
            "ORDER BY createdAt ASC",
    )
    suspend fun getPendingForTask(taskId: Long): List<OccurrenceEntity>

    @Query(
        "UPDATE occurrences SET status = 'EXPIRED', completedAt = :completedAt " +
            "WHERE taskId = :taskId AND status = 'PENDING'",
    )
    suspend fun expirePendingForTask(taskId: Long, completedAt: Long)

    @Query(
        "SELECT id FROM occurrences WHERE status = 'PENDING' " +
            "AND occurrenceDate IS NOT NULL AND occurrenceDate < :today",
    )
    suspend fun getStaleDailyIds(today: LocalDate): List<Long>

    @Query(
        "UPDATE occurrences SET status = 'EXPIRED', completedAt = :completedAt " +
            "WHERE status = 'PENDING' AND occurrenceDate IS NOT NULL AND occurrenceDate < :today",
    )
    suspend fun expireStaleDaily(today: LocalDate, completedAt: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(occurrence: OccurrenceEntity): Long

    /**
     * Reserved for the SPEC's OccurrenceHistory query (stats / review summary). Not consumed by
     * the UI yet; retained intentionally so the spec's read model has a home.
     */
    @Query(
        "SELECT * FROM occurrences WHERE status IN ('TAKEN', 'SKIPPED') " +
            "ORDER BY completedAt DESC",
    )
    fun observeHistory(): Flow<List<OccurrenceEntity>>

    @Upsert
    suspend fun upsert(occurrence: OccurrenceEntity): Long

    @Query(
        "UPDATE occurrences SET " +
            "repeatCount = repeatCount + (CASE WHEN lastNotifiedAt IS NULL THEN 0 ELSE 1 END), " +
            "lastNotifiedAt = :lastNotifiedAt, snoozedUntil = NULL " +
            "WHERE id = :id AND status = 'PENDING'",
    )
    suspend fun markNotifiedIfPending(id: Long, lastNotifiedAt: Long): Int

    @Query(
        "UPDATE occurrences SET snoozedUntil = :snoozedUntil " +
            "WHERE id = :id AND status = 'PENDING'",
    )
    suspend fun setSnoozedUntilIfPending(id: Long, snoozedUntil: Long): Int

    @Query(
        "UPDATE occurrences SET status = :status, completedAt = :completedAt " +
            "WHERE id = :id AND status = 'PENDING'",
    )
    suspend fun markTerminal(id: Long, status: OccurrenceStatus, completedAt: Long): Int

    /**
     * Guarded undo of a just-made Taken/Skip decision. Only rows completed inside the undo window
     * are reverted; EXPIRED rows and rows outside the window are refused. Clears `completedAt` and
     * returns to PENDING so the existing re-arm path can reschedule the nag.
     */
    @Query(
        "UPDATE occurrences SET status = 'PENDING', completedAt = NULL, snoozedUntil = NULL " +
            "WHERE id = :id AND status IN ('TAKEN', 'SKIPPED') " +
            "AND completedAt IS NOT NULL AND completedAt >= :sinceMillis",
    )
    suspend fun revertTerminal(id: Long, sinceMillis: Long): Int
}
