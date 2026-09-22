package com.kimi.reminderapp.dailyreview

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.domain.DailyReviewDecision
import com.kimi.reminderapp.domain.ReminderSchedule
import com.kimi.reminderapp.occurrence
import com.kimi.reminderapp.recurringTask
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Proves the ordering contract of [DailyReviewDecision.snapshotBeforeSweep] against real DAO
 * queries: the overdue count is read before the stale-row sweep expires the rows it is counting.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class DailyReviewOrderingTest {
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
    fun overdueDailyIsCountedBeforeTheSweepExpiresIt() = runTest {
        val taskId = db.taskDao().upsert(recurringTask())
        val pastRows = (1L..3L).map { offset ->
            val date = today.minusDays(offset)
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = date,
                    scheduledAt = ReminderSchedule.localTimeOn(date, LocalTime.of(8, 0), zone),
                    createdAt = offset,
                ),
            )
        }
        val now = ReminderSchedule.localTimeOn(today, LocalTime.of(12, 0), zone)

        val missed = DailyReviewDecision.snapshotBeforeSweep(
            captureReviewSnapshot = {
                db.occurrenceDao().countOverdueDaily(today) + db.occurrenceDao().countOverdueTodo(now)
            },
            sweepStaleRows = { db.occurrenceDao().expireStaleDaily(today, completedAt = 99L) },
        )

        assertEquals(3, missed)
        // After the sweep the same query reads zero, so the snapshot above had to run first.
        assertEquals(0, db.occurrenceDao().countOverdueDaily(today))
        pastRows.forEach { id ->
            assertEquals(OccurrenceStatus.EXPIRED, db.occurrenceDao().getById(id)!!.status)
        }
    }
}
