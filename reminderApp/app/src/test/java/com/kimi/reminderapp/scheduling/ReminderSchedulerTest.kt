package com.kimi.reminderapp.scheduling

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.domain.ReminderSchedule
import com.kimi.reminderapp.notifications.NotificationChannels
import com.kimi.reminderapp.notifications.Notifications
import com.kimi.reminderapp.occurrence
import com.kimi.reminderapp.recurringTask
import com.kimi.reminderapp.resetAppDatabase
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ReminderSchedulerTest {
    private val zone: ZoneId = ZoneId.systemDefault()
    private val today: LocalDate = LocalDate.now(zone)
    private lateinit var context: Application
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannels.ensure(context)
        resetAppDatabase(context)
        db = AppDatabase.get(context)
    }

    @After
    fun tearDown() {
        resetAppDatabase(context)
    }

    @Test
    fun disabledReminderChannelDisarmsAndReenablingResumes() {
        val taskId = runBlocking { db.taskDao().upsert(recurringTask()) }
        val occurrenceId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = today,
                    scheduledAt = System.currentTimeMillis() + 60 * 60 * 1000,
                    createdAt = 0L,
                ),
            )
        }
        val task = runBlocking { db.taskDao().getById(taskId) }!!
        val occurrence = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))

        setReminderChannelImportance(NotificationManager.IMPORTANCE_NONE)
        assertFalse(Permissions.notificationsGranted(context))

        AlarmScheduler(context).schedule(occurrence, task)
        assertTrue(alarms.scheduledAlarms.isEmpty())

        runBlocking { ReminderScheduler.ensureNextAndRearm(context) }
        assertTrue(alarms.scheduledAlarms.isEmpty())

        setReminderChannelImportance(NotificationManager.IMPORTANCE_HIGH)
        assertTrue(Permissions.notificationsGranted(context))

        runBlocking { ReminderScheduler.ensureNextAndRearm(context) }
        assertTrue(alarms.scheduledAlarms.isNotEmpty())
    }

    @Test
    fun sweepExpiresStalePendingRowAndCancelsItsNotification() {
        val taskId = runBlocking { db.taskDao().upsert(recurringTask()) }
        val staleDate = today.minusDays(1)
        val staleId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = staleDate,
                    scheduledAt = ReminderSchedule.localTimeOn(
                        staleDate,
                        LocalTime.of(8, 0),
                        zone,
                    ),
                    createdAt = 0L,
                ),
            )
        }
        val task = runBlocking { db.taskDao().getById(taskId) }!!
        val stale = runBlocking { db.occurrenceDao().getById(staleId) }!!
        Notifications.showReminder(context, task, stale)
        val notifications = shadowOf(context.getSystemService(NotificationManager::class.java))
        assertNotNull(notifications.getNotification(Notifications.notificationIdFor(staleId)))

        runBlocking { ReminderScheduler.ensureNextAndRearm(context) }

        assertEquals(
            OccurrenceStatus.EXPIRED,
            runBlocking { db.occurrenceDao().getById(staleId) }!!.status,
        )
        assertNull(notifications.getNotification(Notifications.notificationIdFor(staleId)))
    }

    @Test
    fun sweepKeepsAStaleUnresolvedDoseVisibleAsMissed() {
        val taskId = runBlocking { db.taskDao().upsert(recurringTask()) }
        val staleDate = today.minusDays(1)
        val staleId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = staleDate,
                    scheduledAt = ReminderSchedule.localTimeOn(
                        staleDate,
                        LocalTime.of(8, 0),
                        zone,
                    ),
                    createdAt = 0L,
                ),
            )
        }

        runBlocking { ReminderScheduler.ensureNextAndRearm(context) }

        assertEquals(
            OccurrenceStatus.EXPIRED,
            runBlocking { db.occurrenceDao().getById(staleId) }!!.status,
        )
        val missed = runBlocking { db.occurrenceDao().observeMissedDoses(today).first() }
        assertEquals(listOf(staleId), missed.map { it.occurrenceId })
    }

    private fun setReminderChannelImportance(importance: Int) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.getNotificationChannel(NotificationChannels.REMINDER_ALARM)!!.importance = importance
    }
}
