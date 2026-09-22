package com.kimi.reminderapp.scheduling

import android.app.AlarmManager
import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.notifications.NotificationChannels
import com.kimi.reminderapp.occurrence
import com.kimi.reminderapp.recurringTask
import com.kimi.reminderapp.resetAppDatabase
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class BootReceiverGrantTest {
    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannels.ensure(context)
        resetAppDatabase(context)
    }

    @After
    fun tearDown() {
        resetAppDatabase(context)
    }

    @Test
    fun exactAlarmGrantActionRunsReArm() {
        assertReArmExpiresStale(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)
    }

    @Test
    fun bootCompletedActionRunsReArm() {
        assertReArmExpiresStale(Intent.ACTION_BOOT_COMPLETED)
    }

    private fun assertReArmExpiresStale(action: String) {
        val db = AppDatabase.get(context)
        val taskId = runBlocking { db.taskDao().upsert(recurringTask()) }
        val staleId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = LocalDate.now().minusDays(1),
                    scheduledAt = 0L,
                    createdAt = 0L,
                ),
            )
        }
        assertEquals(OccurrenceStatus.PENDING, statusOf(db, staleId))

        BootReceiver().onReceive(context, Intent(action))

        runBlocking {
            withTimeout(5_000) {
                while (statusOf(db, staleId) != OccurrenceStatus.EXPIRED) {
                    delay(10)
                }
            }
        }
        assertEquals(OccurrenceStatus.EXPIRED, statusOf(db, staleId))
    }

    private fun statusOf(db: AppDatabase, occurrenceId: Long): OccurrenceStatus? =
        runBlocking { db.occurrenceDao().getById(occurrenceId) }?.status
}
