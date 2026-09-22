package com.kimi.reminderapp.notifications

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.occurrence
import com.kimi.reminderapp.recurringTask
import com.kimi.reminderapp.resetAppDatabase
import com.kimi.reminderapp.scheduling.AlarmScheduler
import com.kimi.reminderapp.todoTask
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
@Suppress("DEPRECATION")
class ReminderAlertServiceTest {
    private val zone: ZoneId = ZoneId.systemDefault()
    private val today: LocalDate = LocalDate.now(zone)
    private lateinit var context: Application
    private lateinit var db: AppDatabase

    private val notificationManager by lazy {
        context.getSystemService(NotificationManager::class.java)
    }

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
    fun pendingOccurrencePostsAPersistentSilentFgsNotification() {
        val occurrenceId = seedPending()

        val controller = start(occurrenceId)

        val shadow = shadowOf(controller.get())
        val notification = shadow.lastForegroundNotification
        assertNotNull(notification)
        assertEquals(NotificationChannels.REMINDER_ALARM_FGS, notification!!.channelId)
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(
            Notifications.notificationIdFor(occurrenceId),
            shadow.lastForegroundNotificationId,
        )
        assertFalse(shadow.isForegroundStopped)
        controller.destroy()
    }

    @Test
    fun snoozeConfirmationSurvivesTheServiceStop() {
        val occurrenceId = seedPending()
        val controller = start(occurrenceId)
        val alert = shadowOf(controller.get()).lastForegroundNotification
        assertNotNull(alert)
        assertTrue(alert!!.flags and Notification.FLAG_ONGOING_EVENT != 0)

        val snoozeIntent = shadowOf(alert.actions[2].actionIntent).savedIntent
        val receiver = NotificationActionReceiver(Dispatchers.Unconfined)
        receiver.onReceive(context, snoozeIntent)
        runBlocking { withTimeout(10_000) { receiver.lastJob?.join() } }

        controller.destroy()

        val confirmation = shadowOf(notificationManager)
            .getNotification(Notifications.notificationIdFor(occurrenceId))
        assertNotNull(confirmation)
        assertEquals(NotificationChannels.REMINDER_ALARM, confirmation!!.channelId)
        assertEquals(Notification.PRIORITY_LOW, confirmation.priority)
        assertEquals(0, confirmation.flags and Notification.FLAG_ONGOING_EVENT)
        val snoozedUntil = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!.snoozedUntil
        assertNotNull(snoozedUntil)

        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        assertEquals(1, alarms.scheduledAlarms.size)
        assertEquals(snoozedUntil, alarms.scheduledAlarms.single().triggerAtTime)
        assertEquals(
            AlarmScheduler.requestCode(occurrenceId),
            shadowOf(alarms.scheduledAlarms.single().operation).requestCode,
        )
    }

    @Test
    fun terminalOccurrenceBailsWithoutRinging() {
        val occurrenceId = seed(
            status = OccurrenceStatus.TAKEN,
            completedAt = System.currentTimeMillis(),
        )

        val controller = start(occurrenceId)

        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
        controller.destroy()
    }

    @Test
    fun archivedTaskOccurrenceBailsWithoutRinging() {
        val taskId = runBlocking { db.taskDao().upsert(recurringTask(archived = true)) }
        val occurrenceId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(taskId = taskId, occurrenceDate = today, scheduledAt = 5_000L, createdAt = 0L),
            )
        }

        val controller = start(occurrenceId)

        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
        controller.destroy()
    }

    @Test
    fun disabledReminderChannelBailsWithoutRinging() {
        val occurrenceId = seedPending()
        context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(NotificationChannels.REMINDER_ALARM)!!
            .importance = NotificationManager.IMPORTANCE_NONE
        assertFalse(com.kimi.reminderapp.scheduling.Permissions.notificationsGranted(context))

        val controller = start(occurrenceId)

        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
        controller.destroy()
    }

    @Test
    fun placeholderForegroundFailureDegradesToTheNotificationOnlyAlert() {
        val occurrenceId = seedPending()

        val controller = start(occurrenceId, failOnCall = 1)

        val notification = shadowOf(notificationManager)
            .getNotification(Notifications.notificationIdFor(occurrenceId))
        assertNotNull(notification)
        assertEquals(NotificationChannels.REMINDER_ALARM, notification!!.channelId)
        assertEquals(0, notification.flags and Notification.FLAG_ONGOING_EVENT)
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
        controller.destroy()
    }

    @Test
    fun realForegroundFailureDegradesToTheNotificationOnlyAlert() {
        val occurrenceId = seedPending()

        val controller = start(occurrenceId, failOnCall = 2)

        val notification = shadowOf(notificationManager)
            .getNotification(Notifications.notificationIdFor(occurrenceId))
        assertNotNull(notification)
        assertEquals(NotificationChannels.REMINDER_ALARM, notification!!.channelId)
        assertEquals(0, notification.flags and Notification.FLAG_ONGOING_EVENT)
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
        controller.destroy()
    }

    @Test
    fun aFinishedOneShotAlertBecomesDismissible() {
        val occurrenceId = seedOneShotPending()
        val controller = start(occurrenceId)
        val ongoing = shadowOf(controller.get()).lastForegroundNotification
        assertNotNull(ongoing)
        assertTrue(ongoing!!.flags and Notification.FLAG_ONGOING_EVENT != 0)

        controller.get().finishRing()

        val finished = shadowOf(notificationManager)
            .getNotification(Notifications.notificationIdFor(occurrenceId))
        assertNotNull(finished)
        assertEquals(NotificationChannels.REMINDER_ALARM_FGS, finished!!.channelId)
        assertEquals(0, finished.flags and Notification.FLAG_ONGOING_EVENT)
        controller.destroy()
    }

    @Test
    fun aFinishedRepeatingAlertStaysOngoingWhileAFutureAlarmExists() {
        val occurrenceId = seedRepeatingPending()
        val controller = start(occurrenceId)

        controller.get().finishRing()

        val finished = shadowOf(notificationManager)
            .getNotification(Notifications.notificationIdFor(occurrenceId))
        assertNotNull(finished)
        assertTrue(finished!!.flags and Notification.FLAG_ONGOING_EVENT != 0)
        controller.destroy()
    }

    private fun seedPending(): Long =
        seed(status = OccurrenceStatus.PENDING, completedAt = null)

    private fun seed(status: OccurrenceStatus, completedAt: Long?): Long {
        val taskId = runBlocking { db.taskDao().upsert(recurringTask()) }
        return runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = today,
                    scheduledAt = 5_000L,
                    status = status,
                    completedAt = completedAt,
                    createdAt = 0L,
                ),
            )
        }
    }

    private fun seedOneShotPending(): Long {
        val taskId = runBlocking { db.taskDao().upsert(todoTask(dueAt = 1_000L)) }
        return runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = null,
                    scheduledAt = 1_000L,
                    lastNotifiedAt = 1_000L,
                    createdAt = 0L,
                ),
            )
        }
    }

    private fun seedRepeatingPending(): Long {
        val task = recurringTask(
            quietHoursStart = LocalTime.of(0, 0),
            quietHoursEnd = LocalTime.of(0, 0),
        )
        val taskId = runBlocking { db.taskDao().upsert(task) }
        return runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = today.plusDays(1),
                    scheduledAt = 1_000L,
                    lastNotifiedAt = System.currentTimeMillis(),
                    createdAt = 0L,
                ),
            )
        }
    }

    private fun start(
        occurrenceId: Long,
        failOnCall: Int? = null,
    ): ServiceController<ReminderAlertService> {
        val intent = ReminderAlertService.startIntent(context, occurrenceId)
        val controller = Robolectric.buildService(ReminderAlertService::class.java, intent)
        val service = controller.create().get()
        service.startForegroundFailure = failOnCall
        controller.startCommand(0, 0)
        runBlocking { withTimeout(10_000) { service.lastJob?.join() } }
        return controller
    }
}
