package com.kimi.reminderapp.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.ListKind
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.domain.ReminderSchedule
import com.kimi.reminderapp.occurrence
import com.kimi.reminderapp.recurringTask
import com.kimi.reminderapp.todoTask
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class OccurrenceMaterializerTest {
    private val zone: ZoneId = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 9, 12)
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun ensureTodayCreatesExactlyOnePendingOccurrence() = runTest {
        val taskId = db.taskDao().upsert(recurringTask(scheduledTime = LocalTime.of(8, 0)))
        val expected = ReminderSchedule.localTimeOn(today, LocalTime.of(8, 0), zone)

        OccurrenceMaterializer.ensureToday(db, today, zone)
        OccurrenceMaterializer.ensureToday(db, today, zone)

        assertEquals(1, occurrenceCount(taskId))
        val occurrence = db.occurrenceDao().getForTaskAndDate(taskId, today)
        assertNotNull(occurrence)
        assertEquals(OccurrenceStatus.PENDING, occurrence!!.status)
        assertEquals(expected, occurrence.scheduledAt)
    }

    @Test
    fun ensureTodaySkipsArchivedTasks() = runTest {
        val taskId = db.taskDao().upsert(recurringTask(archived = true))

        OccurrenceMaterializer.ensureToday(db, today, zone)

        assertEquals(0, occurrenceCount(taskId))
    }

    @Test
    fun ensureNextMaterializesTodayWhenTheTimeIsStillAhead() = runTest {
        val taskId = db.taskDao().upsert(recurringTask(scheduledTime = LocalTime.of(8, 0)))
        val now = ReminderSchedule.localTimeOn(today, LocalTime.of(7, 0), zone)

        OccurrenceMaterializer.ensureNext(db, now, zone)

        assertNotNull(db.occurrenceDao().getForTaskAndDate(taskId, today))
        assertNull(db.occurrenceDao().getForTaskAndDate(taskId, today.plusDays(1)))
    }

    @Test
    fun ensureNextCrossesTheDayBoundaryWhenTheTimeHasPassed() = runTest {
        val taskId = db.taskDao().upsert(recurringTask(scheduledTime = LocalTime.of(8, 0)))
        val now = ReminderSchedule.localTimeOn(today, LocalTime.of(9, 0), zone)
        val tomorrow = today.plusDays(1)

        OccurrenceMaterializer.ensureNext(db, now, zone)

        assertNull(db.occurrenceDao().getForTaskAndDate(taskId, today))
        val tomorrowOccurrence = db.occurrenceDao().getForTaskAndDate(taskId, tomorrow)
        assertNotNull(tomorrowOccurrence)
        assertEquals(
            ReminderSchedule.localTimeOn(tomorrow, LocalTime.of(8, 0), zone),
            tomorrowOccurrence!!.scheduledAt,
        )
    }

    @Test
    fun ensureTodaySkipsArchivedTasksWithEnsureNext() = runTest {
        val taskId = db.taskDao().upsert(recurringTask(archived = true))
        val now = ReminderSchedule.localTimeOn(today, LocalTime.of(9, 0), zone)

        OccurrenceMaterializer.ensureNext(db, now, zone)

        assertEquals(0, occurrenceCount(taskId))
    }

    @Test
    fun oneShotTasksAreNeverMaterialized() = runTest {
        val taskId = db.taskDao().upsert(todoTask(dueAt = 1_000L))
        val now = ReminderSchedule.localTimeOn(today, LocalTime.of(9, 0), zone)

        OccurrenceMaterializer.ensureToday(db, today, zone)
        OccurrenceMaterializer.ensureNext(db, now, zone)

        assertEquals(0, occurrenceCount(taskId))
    }

    @Test
    fun ensureNextStopsAtTheForwardSearchBound() = runTest {
        val taskId = db.taskDao().upsert(recurringTask(scheduledTime = LocalTime.of(8, 0)))
        val now = ReminderSchedule.localTimeOn(today, LocalTime.of(9, 0), zone)
        val start = today.plusDays(1)
        // Fill every date the bounded search is allowed to probe with a terminal row.
        for (offset in 0L..OccurrenceMaterializer.MAX_FORWARD_SEARCH_DAYS) {
            val date = start.plusDays(offset)
            db.occurrenceDao().upsert(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = date,
                    scheduledAt = ReminderSchedule.localTimeOn(date, LocalTime.of(8, 0), zone),
                    status = OccurrenceStatus.SKIPPED,
                    completedAt = 1L,
                ),
            )
        }

        OccurrenceMaterializer.ensureNext(db, now, zone)

        // The first open date sits one day past the bound: the search must stop, not run on.
        assertNull(
            db.occurrenceDao().getForTaskAndDate(
                taskId,
                start.plusDays(OccurrenceMaterializer.MAX_FORWARD_SEARCH_DAYS + 1),
            ),
        )
    }

    @Test
    fun recomputeTodayReDerivesScheduledAtInANewZone() = runTest {
        val utc = ZoneId.of("UTC")
        val newYork = ZoneId.of("America/New_York")
        val taskId = db.taskDao().upsert(recurringTask(scheduledTime = LocalTime.of(8, 0)))
        db.occurrenceDao().upsert(
            occurrence(
                taskId = taskId,
                occurrenceDate = today,
                scheduledAt = ReminderSchedule.localTimeOn(today, LocalTime.of(8, 0), utc),
                lastNotifiedAt = 111L,
                snoozedUntil = 222L,
                repeatCount = 3,
            ),
        )

        OccurrenceMaterializer.recomputeToday(db, today, newYork)

        val after = db.occurrenceDao().getForTaskAndDate(taskId, today)!!
        assertEquals(
            ReminderSchedule.localTimeOn(today, LocalTime.of(8, 0), newYork),
            after.scheduledAt,
        )
        assertNotEquals(
            ReminderSchedule.localTimeOn(today, LocalTime.of(8, 0), utc),
            after.scheduledAt,
        )
        // A pure timezone shift is not a schedule edit: the notification/repeat state survives.
        assertEquals(111L, after.lastNotifiedAt)
        assertEquals(222L, after.snoozedUntil)
        assertEquals(3, after.repeatCount)
    }

    @Test
    fun recomputeTodayPreservesRepeatCountOnATimezoneShift() = runTest {
        val taskId = db.taskDao().upsert(recurringTask(scheduledTime = LocalTime.of(8, 0)))
        db.occurrenceDao().upsert(
            occurrence(
                taskId = taskId,
                occurrenceDate = today,
                scheduledAt = ReminderSchedule.localTimeOn(
                    today,
                    LocalTime.of(8, 0),
                    ZoneId.of("UTC"),
                ),
                lastNotifiedAt = 500L,
                snoozedUntil = 900L,
                repeatCount = 2,
            ),
        )

        OccurrenceMaterializer.recomputeToday(db, today, ZoneId.of("Asia/Tokyo"))

        val after = db.occurrenceDao().getForTaskAndDate(taskId, today)!!
        assertEquals(2, after.repeatCount)
        assertEquals(500L, after.lastNotifiedAt)
        assertEquals(900L, after.snoozedUntil)
    }

    @Test
    fun malformedRecurringTodoIsNotMaterialized() = runTest {
        val taskId = db.taskDao().upsert(
            recurringTask(scheduledTime = LocalTime.of(8, 0)).copy(listKind = ListKind.TODO),
        )
        val now = ReminderSchedule.localTimeOn(today, LocalTime.of(9, 0), zone)

        OccurrenceMaterializer.ensureToday(db, today, zone)
        OccurrenceMaterializer.ensureNext(db, now, zone)
        OccurrenceMaterializer.recomputeToday(db, today, ZoneId.of("America/New_York"))

        assertEquals(0, occurrenceCount(taskId))
    }

    @Test
    fun recomputeTodayLeavesTerminalOccurrencesUntouched() = runTest {
        val taskId = db.taskDao().upsert(recurringTask(scheduledTime = LocalTime.of(8, 0)))
        val originalScheduledAt = ReminderSchedule.localTimeOn(today, LocalTime.of(8, 0), zone)
        db.occurrenceDao().upsert(
            occurrence(
                taskId = taskId,
                occurrenceDate = today,
                scheduledAt = originalScheduledAt,
                status = OccurrenceStatus.TAKEN,
                completedAt = 42L,
            ),
        )

        OccurrenceMaterializer.recomputeToday(db, today, ZoneId.of("America/New_York"))

        val after = db.occurrenceDao().getForTaskAndDate(taskId, today)!!
        assertEquals(originalScheduledAt, after.scheduledAt)
        assertEquals(OccurrenceStatus.TAKEN, after.status)
    }

    private fun occurrenceCount(taskId: Long): Int =
        db.openHelper.readableDatabase
            .query("SELECT COUNT(*) FROM occurrences WHERE taskId = ?", arrayOf(taskId))
            .use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }
}
