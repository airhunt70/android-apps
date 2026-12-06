package com.kimi.englishlessonapp.reminder

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.prefs.PreferencesRepository
import com.kimi.englishlessonapp.prefs.userPreferencesDataStore
import com.kimi.englishlessonapp.srs.Grade
import com.kimi.englishlessonapp.srs.ReviewLog
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowNotificationManager

/**
 * End-to-end wiring for the worker: prefs → gates → notification → reschedule. Kept as sequential
 * runs in one test so the process-wide DataStore/WorkManager singletons are exercised in order.
 */
@RunWith(AndroidJUnit4::class)
class DailyReminderWorkerTest {
    private lateinit var context: Context
    private lateinit var prefs: PreferencesRepository
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>())
                .grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        prefs = PreferencesRepository(context.userPreferencesDataStore)
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        DailyReminderWorker.databaseProvider = { database }
    }

    @After
    fun tearDown() {
        DailyReminderWorker.databaseProvider = { AppDatabase.get(it) }
        database.close()
    }

    private fun notifications(): ShadowNotificationManager =
        Shadows.shadowOf(context.getSystemService(NotificationManager::class.java))

    private suspend fun runWorker(): ListenableWorker.Result =
        TestListenableWorkerBuilder<DailyReminderWorker>(context).build().doWork()

    private suspend fun enqueuedWorkCount(): Int =
        WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(ReminderScheduler.WORK_NAME)
            .get()
            .count { it.state == WorkInfo.State.ENQUEUED }

    @Test
    fun workerPostsWhenGatesPassAndSkipsAfterStudyingAndWhenDisabled() = runTest {
        val today = Instant.now()

        // 1) Enabled, permitted, not studied today → post + reschedule.
        prefs.setDailyReminderEnabled(true)
        prefs.setReminderTime("19:00")
        Notifications.cancel(context)

        val first = runWorker()

        assertTrue(first is ListenableWorker.Result.Success)
        assertEquals(1, notifications().size())
        assertEquals(1, enqueuedWorkCount())

        // 2) Studied today → no post, but the chain continues.
        Notifications.cancel(context)
        ReminderScheduler.cancel(context)
        database.overlayDao().insertReviewLog(
            ReviewLog(
                cardKey = "core/lsn1/recognition/a",
                grade = Grade.GOOD,
                reviewedAt = today,
                priorIntervalDays = 0.0,
                nextIntervalDays = 1.0,
                ease = 2.5,
                elapsedDays = 0,
                scheduledDays = 1,
                stability = null,
                difficulty = null,
                isNewCard = false,
            ),
        )

        runWorker()

        assertEquals(0, notifications().size())
        assertEquals(1, enqueuedWorkCount())

        // 3) Disabled → never posts and stops rescheduling.
        Notifications.cancel(context)
        ReminderScheduler.cancel(context)
        prefs.setDailyReminderEnabled(false)

        runWorker()

        assertEquals(0, notifications().size())
        assertEquals(0, enqueuedWorkCount())
    }

    @Test
    fun workerSelfRescheduleLeavesExactlyOneEnqueuedWork() = runTest {
        prefs.setDailyReminderEnabled(true)
        prefs.setReminderTime("19:00")
        ReminderScheduler.cancel(context)
        Notifications.cancel(context)

        runWorker()

        assertEquals(1, enqueuedWorkCount())
    }
}
