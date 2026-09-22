package com.kimi.reminderapp.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE listKind = 'DAILY' AND archived = 0 ORDER BY createdAt ASC")
    fun observeDaily(): Flow<List<TaskEntity>>

    @Query(
        "SELECT * FROM tasks WHERE listKind = 'TODO' AND archived = 0 " +
            "ORDER BY dueAt IS NULL, dueAt ASC, softDueAt IS NULL, softDueAt ASC, createdAt ASC",
    )
    fun observeTodo(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getById(id: Long): TaskEntity?

    @Query(
        "SELECT * FROM tasks WHERE archived = 0 AND scheduleType = 'RECURRING' " +
            "AND listKind = 'DAILY'",
    )
    suspend fun getActiveRecurring(): List<TaskEntity>

    @Query(
        "SELECT t.title FROM tasks t WHERE t.listKind = 'TODO' AND t.archived = 0 " +
            "AND EXISTS (SELECT 1 FROM occurrences o " +
            "WHERE o.taskId = t.id AND o.status = 'PENDING') " +
            "ORDER BY t.dueAt IS NULL, t.dueAt ASC, " +
            "t.softDueAt IS NULL, t.softDueAt ASC, t.createdAt ASC LIMIT :limit",
    )
    suspend fun getOpenTodoTitles(limit: Int): List<String>

    @Query("SELECT COUNT(*) FROM tasks")
    suspend fun count(): Int

    @Query(
        "SELECT COUNT(*) FROM tasks t WHERE t.listKind = 'TODO' AND t.archived = 0 " +
            "AND EXISTS (SELECT 1 FROM occurrences o WHERE o.taskId = t.id AND o.status = 'PENDING')",
    )
    suspend fun countOpenTodo(): Int

    @Upsert
    suspend fun upsert(task: TaskEntity): Long

    @Query("UPDATE tasks SET archived = 1 WHERE id = :id")
    suspend fun archive(id: Long)
}
