package com.kimi.reminderapp.scheduling

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceDao
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.domain.ReminderSchedule
import com.kimi.reminderapp.domain.RepeatIntervals
import com.kimi.reminderapp.notifications.NotificationChannels
import com.kimi.reminderapp.notifications.Notifications
import com.kimi.reminderapp.occurrence
import com.kimi.reminderapp.recurringTask
import com.kimi.reminderapp.resetAppDatabase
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
@Suppress("DEPRECATION")
class AlarmReceiverTest {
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
    fun nonPendingOccurrenceCancelsAlarmAndNotificationWithoutPosting() {
        val taskId = runBlocking { db.taskDao().upsert(recurringTask()) }
        val occurrenceId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = today,
                    scheduledAt = 5_000L,
                    status = OccurrenceStatus.TAKEN,
                    completedAt = 1L,
                ),
            )
        }
        val savedTask = runBlocking { db.taskDao().getById(taskId) }!!
        val savedOccurrence = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        Notifications.showReminder(context, savedTask, savedOccurrence)
        AlarmScheduler(context).scheduleAt(occurrenceId, System.currentTimeMillis() + 60_000)

        val notifications = shadowOf(notificationManager)
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        assertNotNull(notifications.getNotification(Notifications.notificationIdFor(occurrenceId)))
        assertEquals(1, alarms.scheduledAlarms.size)

        fire(occurrenceId)

        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertNull(notifications.getNotification(Notifications.notificationIdFor(occurrenceId)))
    }

    @Test
    fun expiredOccurrenceFirePostsNothingAndDoesNotResurrect() {
        val taskId = runBlocking { db.taskDao().upsert(recurringTask()) }
        val occurrenceId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = today,
                    scheduledAt = 5_000L,
                    status = OccurrenceStatus.EXPIRED,
                    completedAt = 1L,
                    createdAt = 0L,
                ),
            )
        }

        fire(occurrenceId)

        val after = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        assertEquals(OccurrenceStatus.EXPIRED, after.status)
        assertNull(after.lastNotifiedAt)
        assertNull(
            shadowOf(notificationManager).getNotification(Notifications.notificationIdFor(occurrenceId)),
        )
    }

    @Test
    fun firingPostsAHighPriorityReminderOnTheAlarmChannel() {
        val taskId = runBlocking { db.taskDao().upsert(recurringTask()) }
        val occurrenceId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = today,
                    scheduledAt = ReminderSchedule.localTimeOn(today, LocalTime.of(8, 0), zone),
                    createdAt = 0L,
                ),
            )
        }

        fire(occurrenceId)

        val notification = shadowOf(notificationManager)
            .getNotification(Notifications.notificationIdFor(occurrenceId))
        assertNotNull(notification)
        assertEquals(NotificationChannels.REMINDER_ALARM, notification!!.channelId)
        assertEquals(Notification.PRIORITY_HIGH, notification.priority)
        assertEquals(3, notification.actions.size)
        val after = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        assertNotNull(after.lastNotifiedAt)
        assertEquals(0, after.repeatCount)
    }

    @Test
    fun zeroRowFireCancelsAndAdvancesTheChainWithoutPosting() {
        val taskId = runBlocking {
            db.taskDao().upsert(
                recurringTask(
                    scheduledTime = LocalTime.of(8, 0),
                    quietHoursStart = LocalTime.of(0, 0),
                    quietHoursEnd = LocalTime.of(0, 0),
                ),
            )
        }
        val occurrenceId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = today,
                    scheduledAt = ReminderSchedule.localTimeOn(today, LocalTime.of(8, 0), zone),
                    createdAt = 0L,
                ),
            )
        }
        val staleSnapshot = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        // The row goes terminal between the receiver's read and its conditional write.
        runBlocking { db.occurrenceDao().markTerminal(occurrenceId, OccurrenceStatus.TAKEN, 1L) }

        val savedTask = runBlocking { db.taskDao().getById(taskId) }!!
        val notifications = shadowOf(notificationManager)
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        Notifications.showReminder(context, savedTask, staleSnapshot)
        AlarmScheduler(context).scheduleAt(occurrenceId, System.currentTimeMillis() + 60_000)
        assertNotNull(notifications.getNotification(Notifications.notificationIdFor(occurrenceId)))

        fire(occurrenceId, StaleReadOccurrenceDao(db.occurrenceDao(), staleSnapshot))

        assertEquals(OccurrenceStatus.TAKEN, statusOf(occurrenceId))
        assertNull(notifications.getNotification(Notifications.notificationIdFor(occurrenceId)))
        assertFalse(
            alarms.scheduledAlarms.any {
                shadowOf(it.operation).requestCode == AlarmScheduler.requestCode(occurrenceId)
            },
        )
        val next = runBlocking { db.occurrenceDao().getForTaskAndDate(taskId, today.plusDays(1)) }
        assertNotNull(next)
        assertTrue(
            alarms.scheduledAlarms.any {
                shadowOf(it.operation).requestCode == AlarmScheduler.requestCode(next!!.id)
            },
        )
    }

    @Test
    fun closedWindowFireExpiresTheRowAndAdvancesTheChainWithoutPosting() {
        val taskId = runBlocking {
            db.taskDao().upsert(recurringTask(scheduledTime = LocalTime.of(8, 0)))
        }
        val yesterday = today.minusDays(1)
        val occurrenceId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = yesterday,
                    scheduledAt = ReminderSchedule.localTimeOn(yesterday, LocalTime.of(8, 0), zone),
                    createdAt = 0L,
                ),
            )
        }

        fire(occurrenceId)

        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        assertEquals(OccurrenceStatus.EXPIRED, statusOf(occurrenceId))
        assertTrue(runBlocking { db.occurrenceDao().getPending() }.isNotEmpty())
        assertNull(
            shadowOf(notificationManager).getNotification(Notifications.notificationIdFor(occurrenceId)),
        )
        assertTrue(alarms.scheduledAlarms.isNotEmpty())
    }

    @Test
    fun secondFireIncrementsRepeatCountAndRearmsAtTheRepeatInterval() {
        val taskId = runBlocking {
            db.taskDao().upsert(
                recurringTask(
                    scheduledTime = LocalTime.of(8, 0),
                    quietHoursStart = LocalTime.of(0, 0),
                    quietHoursEnd = LocalTime.of(0, 0),
                ),
            )
        }
        // Tomorrow keeps the end-of-day cutoff beyond the next fire regardless of the wall clock.
        val occurrenceDate = today.plusDays(1)
        val occurrenceId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = occurrenceDate,
                    scheduledAt = ReminderSchedule.localTimeOn(
                        occurrenceDate,
                        LocalTime.of(8, 0),
                        zone,
                    ),
                    lastNotifiedAt = System.currentTimeMillis() - 60_000,
                    repeatCount = 0,
                    createdAt = 0L,
                ),
            )
        }
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))

        fire(occurrenceId)

        val after = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        assertEquals(1, after.repeatCount)
        assertNotNull(after.lastNotifiedAt)
        val expected = after.lastNotifiedAt!! +
            ReminderSchedule.repeatIntervalMillis(RepeatIntervals.DEFAULT_MINUTES)
        assertTrue(alarms.scheduledAlarms.any { it.triggerAtTime == expected })
    }

    @Test
    fun quietHoursSuppressSameDayRepeatWithoutExpiring() {
        val nowTime = ReminderSchedule.localTimeOf(System.currentTimeMillis(), zone)
        val taskId = runBlocking {
            db.taskDao().upsert(
                recurringTask(
                    scheduledTime = LocalTime.of(8, 0),
                    quietHoursStart = nowTime.minusHours(1),
                    quietHoursEnd = nowTime.plusHours(1),
                ),
            )
        }
        val occurrenceId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = today,
                    scheduledAt = ReminderSchedule.localTimeOn(today, LocalTime.of(8, 0), zone),
                    lastNotifiedAt = System.currentTimeMillis() - 60_000,
                    createdAt = 0L,
                ),
            )
        }
        val notifications = shadowOf(notificationManager)
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))

        fire(occurrenceId)

        assertEquals(OccurrenceStatus.PENDING, statusOf(occurrenceId))
        assertNull(notifications.getNotification(Notifications.notificationIdFor(occurrenceId)))
        assertFalse(
            alarms.scheduledAlarms.any {
                shadowOf(it.operation).requestCode == AlarmScheduler.requestCode(occurrenceId)
            },
        )
    }

    @Test
    @Config(sdk = [36])
    fun inexactFallbackSchedulesWhenExactAlarmsAreDisallowed() {
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        assertFalse(Permissions.canScheduleExactAlarms(context))

        AlarmScheduler(context).scheduleAt(
            occurrenceId = 7_001L,
            triggerAtMillis = System.currentTimeMillis() + 60_000,
        )

        val alarm = alarms.scheduledAlarms.single()
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
        assertTrue(alarm.allowWhileIdle)
        assertEquals(-1L, alarm.windowLengthMs)
    }

    @Test
    fun firingStartsTheForegroundAlertServiceWhenEligible() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val taskId = runBlocking { db.taskDao().upsert(recurringTask()) }
        val occurrenceId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = today,
                    scheduledAt = ReminderSchedule.localTimeOn(today, LocalTime.of(8, 0), zone),
                    createdAt = 0L,
                ),
            )
        }
        val started = mutableListOf<Long>()

        fireWithAlertStart(occurrenceId) { _, id ->
            started += id
            true
        }

        assertEquals(listOf(occurrenceId), started)
        // The service owns the notification in that path, so no degraded notification is posted.
        assertNull(
            shadowOf(notificationManager).getNotification(Notifications.notificationIdFor(occurrenceId)),
        )
        assertNotNull(runBlocking { db.occurrenceDao().getById(occurrenceId) }!!.lastNotifiedAt)
    }

    @Test
    fun firingFallsBackToADegradedNotificationWhenTheServiceCannotStart() {
        val taskId = runBlocking { db.taskDao().upsert(recurringTask()) }
        val occurrenceId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = today,
                    scheduledAt = ReminderSchedule.localTimeOn(today, LocalTime.of(8, 0), zone),
                    createdAt = 0L,
                ),
            )
        }

        fireWithAlertStart(occurrenceId) { _, _ -> throw RuntimeException("fgs denied") }

        val notification = shadowOf(notificationManager)
            .getNotification(Notifications.notificationIdFor(occurrenceId))
        assertNotNull(notification)
        assertEquals(NotificationChannels.REMINDER_ALARM, notification!!.channelId)
    }

    private fun fire(occurrenceId: Long, occurrenceDao: OccurrenceDao? = null) {
        val receiver = AlarmReceiver(Dispatchers.Unconfined)
        receiver.occurrenceDaoOverride = occurrenceDao
        // Force the notification-only path so these tests exercise the degraded delivery; the
        // foreground-service path is covered separately.
        receiver.startAlertService = { _, _ -> false }
        val intent = Intent(context, AlarmReceiver::class.java)
            .setAction(AlarmReceiver.ACTION_FIRE)
            .putExtra(Notifications.EXTRA_OCCURRENCE_ID, occurrenceId)
        receiver.onReceive(context, intent)
        runBlocking { withTimeout(10_000) { receiver.lastJob?.join() } }
    }

    private fun fireWithAlertStart(
        occurrenceId: Long,
        start: (android.content.Context, Long) -> Boolean,
    ): AlarmReceiver {
        val receiver = AlarmReceiver(Dispatchers.Unconfined)
        receiver.startAlertService = start
        val intent = Intent(context, AlarmReceiver::class.java)
            .setAction(AlarmReceiver.ACTION_FIRE)
            .putExtra(Notifications.EXTRA_OCCURRENCE_ID, occurrenceId)
        receiver.onReceive(context, intent)
        runBlocking { withTimeout(10_000) { receiver.lastJob?.join() } }
        return receiver
    }

    private class StaleReadOccurrenceDao(
        private val delegate: OccurrenceDao,
        private val snapshot: OccurrenceEntity,
    ) : OccurrenceDao by delegate {
        override suspend fun getById(id: Long): OccurrenceEntity? = snapshot
    }

    private fun statusOf(occurrenceId: Long): OccurrenceStatus? =
        runBlocking { db.occurrenceDao().getById(occurrenceId) }?.status
}
