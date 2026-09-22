package com.kimi.reminderapp.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.occurrence
import com.kimi.reminderapp.recurringTask
import com.kimi.reminderapp.todoTask
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class OccurrenceDaoTest {
    private lateinit var db: AppDatabase
    private lateinit var dao: OccurrenceDao
    private var counter = 0L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        dao = db.occurrenceDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun seed(
        status: OccurrenceStatus,
        lastNotifiedAt: Long? = null,
        repeatCount: Int = 0,
        snoozedUntil: Long? = null,
    ): Long {
        val taskId = db.taskDao().upsert(recurringTask(title = "task-${counter++}"))
        return dao.insertIgnore(
            occurrence(
                taskId = taskId,
                occurrenceDate = LocalDate.of(2026, 9, 12),
                scheduledAt = 1_000L,
                status = status,
                completedAt = if (status == OccurrenceStatus.PENDING) null else 7L,
                snoozedUntil = snoozedUntil,
                lastNotifiedAt = lastNotifiedAt,
                repeatCount = repeatCount,
                createdAt = 0L,
            ),
        )
    }

    @Test
    fun markNotifiedIfPendingIsANoOpOnTerminalRows() = runTest {
        val terminal = listOf(
            OccurrenceStatus.TAKEN,
            OccurrenceStatus.SKIPPED,
            OccurrenceStatus.EXPIRED,
        )
        for (status in terminal) {
            val id = seed(status, lastNotifiedAt = null, repeatCount = 3)

            val affected = dao.markNotifiedIfPending(id, lastNotifiedAt = 999L)

            assertEquals(0, affected)
            val after = dao.getById(id)!!
            assertEquals(status, after.status)
            assertNull(after.lastNotifiedAt)
            assertEquals(3, after.repeatCount)
        }
    }

    @Test
    fun markNotifiedIfPendingDoesNotCountTheFirstFire() = runTest {
        val id = seed(OccurrenceStatus.PENDING, snoozedUntil = 55L)

        val affected = dao.markNotifiedIfPending(id, lastNotifiedAt = 999L)

        assertEquals(1, affected)
        val after = dao.getById(id)!!
        assertEquals(999L, after.lastNotifiedAt)
        assertEquals(0, after.repeatCount)
        assertNull(after.snoozedUntil)
    }

    @Test
    fun markNotifiedIfPendingIncrementsOncePerSubsequentFire() = runTest {
        val id = seed(OccurrenceStatus.PENDING, lastNotifiedAt = null, repeatCount = 0)

        dao.markNotifiedIfPending(id, lastNotifiedAt = 1_000L)
        dao.markNotifiedIfPending(id, lastNotifiedAt = 2_000L)
        dao.markNotifiedIfPending(id, lastNotifiedAt = 3_000L)

        val after = dao.getById(id)!!
        assertEquals(3_000L, after.lastNotifiedAt)
        assertEquals(2, after.repeatCount)
    }

    @Test
    fun countDoneForDateCountsOnlyTaken() = runTest {
        seed(OccurrenceStatus.TAKEN)
        seed(OccurrenceStatus.SKIPPED)
        seed(OccurrenceStatus.EXPIRED)
        seed(OccurrenceStatus.PENDING)

        assertEquals(1, dao.countDoneForDate(LocalDate.of(2026, 9, 12)))
        assertEquals(3, dao.countPendingForDate(LocalDate.of(2026, 9, 12)))
    }

    @Test
    fun countForDateIgnoresOccurrencesOfArchivedTasks() = runTest {
        val date = LocalDate.of(2026, 9, 12)
        seedOccurrence(recurringTask(title = "active"), OccurrenceStatus.TAKEN, date)
        seedOccurrence(
            recurringTask(title = "archived", archived = true),
            OccurrenceStatus.TAKEN,
            date,
        )
        seedOccurrence(
            recurringTask(title = "archived-pending", archived = true),
            OccurrenceStatus.PENDING,
            date,
        )

        assertEquals(1, dao.countDoneForDate(date))
        assertEquals(0, dao.countPendingForDate(date))
    }

    @Test
    fun countForDateIgnoresOccurrencesOfTasksSwitchedToTodo() = runTest {
        val date = LocalDate.of(2026, 9, 12)
        seedOccurrence(todoTask(title = "switched-taken"), OccurrenceStatus.TAKEN, date)
        seedOccurrence(todoTask(title = "switched-expired"), OccurrenceStatus.EXPIRED, date)

        assertEquals(0, dao.countDoneForDate(date))
        assertEquals(0, dao.countPendingForDate(date))
    }

    @Test
    fun countForDateMatchesActiveDailyCardTotal() = runTest {
        val date = LocalDate.of(2026, 9, 12)
        seedOccurrence(recurringTask(title = "taken"), OccurrenceStatus.TAKEN, date)
        seedOccurrence(recurringTask(title = "skipped"), OccurrenceStatus.SKIPPED, date)
        seedOccurrence(recurringTask(title = "pending"), OccurrenceStatus.PENDING, date)
        seedOccurrence(
            recurringTask(title = "archived", archived = true),
            OccurrenceStatus.TAKEN,
            date,
        )

        val done = dao.countDoneForDate(date)
        val pending = dao.countPendingForDate(date)

        assertEquals(1, done)
        assertEquals(2, pending)
        assertEquals(3, done + pending)
    }

    private suspend fun seedOccurrence(
        task: TaskEntity,
        status: OccurrenceStatus,
        date: LocalDate,
    ): Long {
        val taskId = db.taskDao().upsert(task)
        return dao.insertIgnore(
            occurrence(
                taskId = taskId,
                occurrenceDate = date,
                scheduledAt = 1_000L,
                status = status,
                completedAt = if (status == OccurrenceStatus.PENDING) null else 7L,
                createdAt = 0L,
            ),
        )
    }

    @Test
    fun setSnoozedUntilIfPendingIsANoOpOnTerminalRows() = runTest {
        val terminal = listOf(
            OccurrenceStatus.TAKEN,
            OccurrenceStatus.SKIPPED,
            OccurrenceStatus.EXPIRED,
        )
        for (status in terminal) {
            val id = seed(status)

            val affected = dao.setSnoozedUntilIfPending(id, snoozedUntil = 777L)

            assertEquals(0, affected)
            assertNull(dao.getById(id)!!.snoozedUntil)
        }
    }

    @Test
    fun setSnoozedUntilIfPendingUpdatesAPendingRow() = runTest {
        val id = seed(OccurrenceStatus.PENDING)

        val affected = dao.setSnoozedUntilIfPending(id, snoozedUntil = 777L)

        assertEquals(1, affected)
        assertEquals(777L, dao.getById(id)!!.snoozedUntil)
    }

    @Test
    fun markTerminalDoesNotOverwriteAnAlreadyTerminalRow() = runTest {
        for (status in listOf(OccurrenceStatus.EXPIRED, OccurrenceStatus.TAKEN)) {
            val id = seed(status)

            val affected = dao.markTerminal(id, OccurrenceStatus.TAKEN, completedAt = 123L)

            assertEquals(0, affected)
            val after = dao.getById(id)!!
            assertEquals(status, after.status)
            assertEquals(7L, after.completedAt)
        }
    }

    @Test
    fun markTerminalCompletesAPendingRow() = runTest {
        val id = seed(OccurrenceStatus.PENDING)

        val affected = dao.markTerminal(id, OccurrenceStatus.SKIPPED, completedAt = 123L)

        assertEquals(1, affected)
        val after = dao.getById(id)!!
        assertEquals(OccurrenceStatus.SKIPPED, after.status)
        assertEquals(123L, after.completedAt)
    }

    @Test
    fun revertTerminalReopensTakenAndSkippedWithinTheWindow() = runTest {
        for (status in listOf(OccurrenceStatus.TAKEN, OccurrenceStatus.SKIPPED)) {
            val id = seed(status)

            val affected = dao.revertTerminal(id, sinceMillis = 7L)

            assertEquals(1, affected)
            val after = dao.getById(id)!!
            assertEquals(OccurrenceStatus.PENDING, after.status)
            assertNull(after.completedAt)
        }
    }

    @Test
    fun revertTerminalClearsSnoozedUntilSoRearmUsesLastNotified() = runTest {
        val id = seed(OccurrenceStatus.TAKEN, snoozedUntil = 555L)

        val affected = dao.revertTerminal(id, sinceMillis = 7L)

        assertEquals(1, affected)
        val after = dao.getById(id)!!
        assertEquals(OccurrenceStatus.PENDING, after.status)
        assertNull(after.completedAt)
        assertNull(after.snoozedUntil)
    }

    @Test
    fun revertTerminalRefusesACompletionOlderThanTheWindow() = runTest {
        val id = seed(OccurrenceStatus.TAKEN)

        val affected = dao.revertTerminal(id, sinceMillis = 8L)

        assertEquals(0, affected)
        val after = dao.getById(id)!!
        assertEquals(OccurrenceStatus.TAKEN, after.status)
        assertEquals(7L, after.completedAt)
    }

    @Test
    fun revertTerminalRefusesExpiredAndPendingRows() = runTest {
        val expired = seed(OccurrenceStatus.EXPIRED)
        val pending = seed(OccurrenceStatus.PENDING)

        assertEquals(0, dao.revertTerminal(expired, sinceMillis = 0L))
        assertEquals(0, dao.revertTerminal(pending, sinceMillis = 0L))
        assertEquals(OccurrenceStatus.EXPIRED, dao.getById(expired)!!.status)
        assertEquals(OccurrenceStatus.PENDING, dao.getById(pending)!!.status)
    }

    @Test
    fun observeMissedDosesReturnsPriorDayUnresolvedActiveDailyRows() = runTest {
        val taskId = db.taskDao().upsert(recurringTask(title = "Prior"))
        val priorId = dao.insertIgnore(
            occurrence(
                taskId = taskId,
                occurrenceDate = LocalDate.of(2026, 9, 11),
                scheduledAt = 1_000L,
                status = OccurrenceStatus.PENDING,
                createdAt = 0L,
            ),
        )
        val sweptTask = db.taskDao().upsert(recurringTask(title = "Swept"))
        val sweptId = dao.insertIgnore(
            occurrence(
                taskId = sweptTask,
                occurrenceDate = LocalDate.of(2026, 9, 11),
                scheduledAt = 1_000L,
                status = OccurrenceStatus.EXPIRED,
                completedAt = 5L,
                createdAt = 0L,
            ),
        )
        // Today's pending row is not "missed" yet.
        dao.insertIgnore(
            occurrence(
                taskId = taskId,
                occurrenceDate = LocalDate.of(2026, 9, 12),
                scheduledAt = 2_000L,
                status = OccurrenceStatus.PENDING,
                createdAt = 0L,
            ),
        )
        // A prior terminal row is resolved, not missed.
        val takenTask = db.taskDao().upsert(recurringTask(title = "Taken"))
        dao.insertIgnore(
            occurrence(
                taskId = takenTask,
                occurrenceDate = LocalDate.of(2026, 9, 11),
                scheduledAt = 1_000L,
                status = OccurrenceStatus.TAKEN,
                completedAt = 5L,
                createdAt = 0L,
            ),
        )
        // An archived task never surfaces.
        val archivedTask = db.taskDao().upsert(recurringTask(title = "Archived", archived = true))
        dao.insertIgnore(
            occurrence(
                taskId = archivedTask,
                occurrenceDate = LocalDate.of(2026, 9, 11),
                scheduledAt = 1_000L,
                status = OccurrenceStatus.PENDING,
                createdAt = 0L,
            ),
        )

        val missed = dao.observeMissedDoses(LocalDate.of(2026, 9, 12)).first()

        assertEquals(2, missed.size)
        assertEquals(setOf(priorId, sweptId), missed.map { it.occurrenceId }.toSet())
    }
}
