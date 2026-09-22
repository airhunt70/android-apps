package com.kimi.reminderapp.dailyreview

import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.domain.ReminderSchedule
import com.kimi.reminderapp.notifications.NotificationChannels
import com.kimi.reminderapp.notifications.Notifications
import com.kimi.reminderapp.occurrence
import com.kimi.reminderapp.recurringTask
import com.kimi.reminderapp.resetAppDatabase
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * End-to-end check of [DailyReviewWorker]: a missed past-day dose is expired by the sweep but is
 * still reported in the posted review, which only happens if the snapshot runs before the sweep.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class DailyReviewWorkerTest {
    private val zone: ZoneId = ZoneId.systemDefault()
    private lateinit var context: Application
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannels.ensure(context)
        resetAppDatabase(context)
        File(context.filesDir, "datastore/daily_review.preferences_pb").delete()
        db = AppDatabase.get(context)
    }

    @After
    fun tearDown() {
        resetAppDatabase(context)
    }

    @Test
    fun overdueDoseIsReportedAndAlsoSwept() = runTest {
        val today = LocalDate.now(zone)
        val taskId = runBlocking {
            db.taskDao().upsert(recurringTask(scheduledTime = LocalTime.of(8, 0)))
        }
        val missedDate = today.minusDays(2)
        runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = missedDate,
                    scheduledAt = ReminderSchedule.localTimeOn(
                        missedDate,
                        LocalTime.of(8, 0),
                        zone,
                    ),
                    createdAt = 0L,
                ),
            )
        }

        val worker = TestListenableWorkerBuilder
            .from(context, DailyReviewWorker::class.java)
            .build()
        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(
            OccurrenceStatus.EXPIRED,
            runBlocking { db.occurrenceDao().getForTaskAndDate(taskId, missedDate) }!!.status,
        )

        val review = shadowOf(context.getSystemService(NotificationManager::class.java))
            .getNotification(Notifications.DAILY_REVIEW_ID)
        assertNotNull(review)
        assertTrue(shadowOf(review).bigText.toString().contains("overdue"))
    }
}
