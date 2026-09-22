package com.kimi.reminderapp.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.occurrence
import com.kimi.reminderapp.recurringTask
import com.kimi.reminderapp.todoTask
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class ReminderRepositoryTest {
    private val today = LocalDate.of(2026, 9, 12)
    private lateinit var db: AppDatabase
    private lateinit var repository: ReminderRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = ReminderRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun completedTodoWithUnchangedScheduleDoesNotCreateGhostOccurrence() = runTest {
        val now = 1_000L
        val first = repository.saveTodo(todoTask(dueAt = 5_000L), now)
        val terminalId = first.occurrence!!.id
        repository.markTerminal(terminalId, OccurrenceStatus.TAKEN, now)

        val second = repository.saveTodo(todoTask(id = first.task.id, dueAt = 5_000L), now)

        assertNull(second.occurrence)
        assertEquals(1, occurrenceCount(first.task.id))
        assertEquals(OccurrenceStatus.TAKEN, db.occurrenceDao().getById(terminalId)!!.status)
    }

    @Test
    fun changedScheduleReopensTheSameRowAndClearsOccurrenceDate() = runTest {
        val now = 1_000L
        val first = repository.saveTodo(todoTask(dueAt = 5_000L), now)
        val terminalId = first.occurrence!!.id
        repository.markTerminal(terminalId, OccurrenceStatus.TAKEN, now)

        val second = repository.saveTodo(todoTask(id = first.task.id, dueAt = 9_000L), now)

        val reopened = second.occurrence
        assertNotNull(reopened)
        assertEquals(terminalId, reopened!!.id)
        assertEquals(OccurrenceStatus.PENDING, reopened.status)
        assertNull(reopened.occurrenceDate)
        assertEquals(9_000L, reopened.scheduledAt)
        assertEquals(1, occurrenceCount(first.task.id))
    }

    @Test
    fun switchingDailyToTodoExpiresThePendingOrphan() = runTest {
        val now = 1_000L
        val daily = repository.saveDaily(recurringTask(), today, scheduledAt = 5_000L, now)
        val orphanId = daily.occurrence!!.id

        val switched = repository.saveTodo(todoTask(id = daily.task.id), now)

        assertTrue(orphanId in switched.expiredOccurrenceIds)
        assertEquals(OccurrenceStatus.EXPIRED, db.occurrenceDao().getById(orphanId)!!.status)
    }

    @Test
    fun switchingTodoToDailyExpiresThePendingOrphan() = runTest {
        val now = 1_000L
        val todo = repository.saveTodo(todoTask(dueAt = 5_000L), now)
        val orphanId = todo.occurrence!!.id

        val switched = repository.saveDaily(
            recurringTask(id = todo.task.id),
            today,
            scheduledAt = 6_000L,
            now,
        )

        assertTrue(orphanId in switched.expiredOccurrenceIds)
        assertEquals(OccurrenceStatus.EXPIRED, db.occurrenceDao().getById(orphanId)!!.status)
        assertNotNull(switched.occurrence)
    }

    @Test
    fun savingDailyAgainUpdatesTodaysOccurrenceInsteadOfDuplicating() = runTest {
        val first = repository.saveDaily(recurringTask(), today, scheduledAt = 5_000L, now = 1_000L)
        val occurrenceId = first.occurrence!!.id

        val second = repository.saveDaily(
            recurringTask(id = first.task.id),
            today,
            scheduledAt = 6_000L,
            now = 2_000L,
        )

        val updated = second.occurrence
        assertNotNull(updated)
        assertEquals(occurrenceId, updated!!.id)
        assertEquals(6_000L, updated.scheduledAt)
        assertEquals(1, occurrenceCount(first.task.id))
    }

    @Test
    fun openOneShotQueryOnlySeesUndatedRows() = runTest {
        val taskId = db.taskDao().upsert(todoTask(dueAt = 1_000L))
        val datedId = db.occurrenceDao().upsert(
            occurrence(
                taskId = taskId,
                occurrenceDate = today,
                scheduledAt = 100L,
                createdAt = 1L,
            ),
        )
        val undatedId = db.occurrenceDao().insertIgnore(
            occurrence(taskId = taskId, occurrenceDate = null, scheduledAt = 200L, createdAt = 2L),
        )

        val open = repository.getOpenOneShotForTask(taskId)

        assertNotNull(open)
        assertEquals(undatedId, open!!.id)
        assertNull(open.occurrenceDate)
        assertNotEquals(datedId, open.id)
    }

    @Test
    fun latestOneShotQueryOnlySeesUndatedRows() = runTest {
        val taskId = db.taskDao().upsert(todoTask(dueAt = 1_000L))
        val datedId = db.occurrenceDao().upsert(
            occurrence(
                taskId = taskId,
                occurrenceDate = today,
                scheduledAt = 100L,
                status = OccurrenceStatus.SKIPPED,
                completedAt = 1L,
                createdAt = 99L,
            ),
        )
        val undatedId = db.occurrenceDao().upsert(
            occurrence(
                taskId = taskId,
                occurrenceDate = null,
                scheduledAt = 200L,
                status = OccurrenceStatus.TAKEN,
                completedAt = 1L,
                createdAt = 1L,
            ),
        )

        val latest = db.occurrenceDao().getLatestOneShotForTask(taskId)

        assertNotNull(latest)
        assertEquals(undatedId, latest!!.id)
        assertNotEquals(datedId, latest.id)
    }

    private fun occurrenceCount(taskId: Long): Int =
        db.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM occurrences WHERE taskId = ?", arrayOf(taskId))
            .use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }
}
