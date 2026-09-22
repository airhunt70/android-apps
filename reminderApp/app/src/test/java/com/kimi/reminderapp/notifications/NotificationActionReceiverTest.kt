package com.kimi.reminderapp.notifications

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.R
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceDao
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.data.local.TaskEntity
import com.kimi.reminderapp.domain.ReminderSchedule
import com.kimi.reminderapp.occurrence
import com.kimi.reminderapp.recurringTask
import com.kimi.reminderapp.resetAppDatabase
import com.kimi.reminderapp.scheduling.AlarmScheduler
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
@Suppress("DEPRECATION")
class NotificationActionReceiverTest {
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
        Notifications.cancelUndo(context)
        resetAppDatabase(context)
        db = AppDatabase.get(context)
    }

    @After
    fun tearDown() {
        resetAppDatabase(context)
    }

    @Test
    fun takenMarksTheOccurrenceTerminal() {
        val occurrenceId = seed(recurringTask()) {
            occurrence(occurrenceDate = today, scheduledAt = 5_000L, createdAt = 0L)
        }

        fire(Notifications.ACTION_TAKEN, occurrenceId)

        assertEquals(OccurrenceStatus.TAKEN, statusOf(occurrenceId))
        assertNotNull(runBlocking { db.occurrenceDao().getById(occurrenceId) }!!.completedAt)
    }

    @Test
    fun skipMarksTheOccurrenceTerminal() {
        val occurrenceId = seed(recurringTask()) {
            occurrence(occurrenceDate = today, scheduledAt = 5_000L, createdAt = 0L)
        }

        fire(Notifications.ACTION_SKIP, occurrenceId)

        assertEquals(OccurrenceStatus.SKIPPED, statusOf(occurrenceId))
    }

    @Test
    fun takenOnExpiredOccurrenceIsANoOp() {
        val occurrenceId = seed(recurringTask()) {
            occurrence(
                occurrenceDate = today,
                scheduledAt = 5_000L,
                status = OccurrenceStatus.EXPIRED,
                completedAt = 1L,
                createdAt = 0L,
            )
        }

        fire(Notifications.ACTION_TAKEN, occurrenceId)

        val after = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        assertEquals(OccurrenceStatus.EXPIRED, after.status)
        assertEquals(1L, after.completedAt)
    }

    @Test
    fun skipOnNonPendingOccurrenceIsANoOp() {
        val occurrenceId = seed(recurringTask()) {
            occurrence(
                occurrenceDate = today,
                scheduledAt = 5_000L,
                status = OccurrenceStatus.SKIPPED,
                completedAt = 7L,
                createdAt = 0L,
            )
        }

        fire(Notifications.ACTION_SKIP, occurrenceId)

        val after = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        assertEquals(OccurrenceStatus.SKIPPED, after.status)
        assertEquals(7L, after.completedAt)
    }

    @Test
    fun snoozePostsSilentConfirmationAndSchedulesExactlyOneAlarm() {
        // Date the occurrence tomorrow so the active-window cutoff cannot clamp the snooze.
        val occurrenceDate = today.plusDays(1)
        val scheduledAt = System.currentTimeMillis() + 60 * 60 * 1000
        val occurrenceId = seed(recurringTask()) {
            occurrence(occurrenceDate = occurrenceDate, scheduledAt = scheduledAt, createdAt = 0L)
        }

        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        val before = System.currentTimeMillis()
        fire(Notifications.ACTION_SNOOZE, occurrenceId)
        val observedAt = System.currentTimeMillis()
        val snoozedUntil = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!.snoozedUntil!!

        // The receiver stamps System.currentTimeMillis() while handling, so only the bracket
        // [before, observedAt] is guaranteed to contain its "now".
        assertTrue(
            snoozedUntil in ReminderSchedule.snoozeUntilMillis(before)..
                ReminderSchedule.snoozeUntilMillis(observedAt),
        )

        assertEquals(1, alarms.scheduledAlarms.size)
        assertEquals(snoozedUntil, alarms.scheduledAlarms.single().triggerAtTime)

        val notification = shadowOf(notificationManager)
            .getNotification(Notifications.notificationIdFor(occurrenceId))
        assertNotNull(notification)
        assertEquals(Notification.PRIORITY_LOW, notification!!.priority)
        assertNull(notification.sound)
        assertTrue(notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
    }

    @Test
    fun snoozeAtRepeatCapIsRefusedWithoutSchedulingOrConfirming() {
        val scheduledAt = System.currentTimeMillis() + 60 * 60 * 1000
        val occurrenceId = seed(recurringTask(maxRepeats = 2)) {
            occurrence(
                occurrenceDate = today.plusDays(1),
                scheduledAt = scheduledAt,
                lastNotifiedAt = scheduledAt - 60 * 1000,
                repeatCount = 2,
                createdAt = 0L,
            )
        }

        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        fire(Notifications.ACTION_SNOOZE, occurrenceId)

        assertNull(runBlocking { db.occurrenceDao().getById(occurrenceId) }!!.snoozedUntil)
        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertNull(
            shadowOf(notificationManager).getNotification(Notifications.notificationIdFor(occurrenceId)),
        )
        assertEquals(OccurrenceStatus.PENDING, statusOf(occurrenceId))
    }

    @Test
    fun snoozeOnNonPendingOccurrenceIsANoOp() {
        val occurrenceDate = today.plusDays(1)
        val scheduledAt = System.currentTimeMillis() + 60 * 60 * 1000
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
        val terminal = listOf(
            OccurrenceStatus.TAKEN,
            OccurrenceStatus.SKIPPED,
            OccurrenceStatus.EXPIRED,
        )
        for (status in terminal) {
            val occurrenceId = seed(recurringTask()) {
                occurrence(
                    occurrenceDate = occurrenceDate,
                    scheduledAt = scheduledAt,
                    status = status,
                    completedAt = 1L,
                    createdAt = 0L,
                )
            }

            fire(Notifications.ACTION_SNOOZE, occurrenceId)

            val after = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
            assertEquals(status, after.status)
            assertNull(after.snoozedUntil)
            assertNull(
                shadowOf(notificationManager)
                    .getNotification(Notifications.notificationIdFor(occurrenceId)),
            )
        }
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun snoozeZeroRowRaceDoesNotConfirmOrRearm() {
        val occurrenceDate = today.plusDays(1)
        val scheduledAt = System.currentTimeMillis() + 60 * 60 * 1000
        val occurrenceId = seed(recurringTask()) {
            occurrence(occurrenceDate = occurrenceDate, scheduledAt = scheduledAt, createdAt = 0L)
        }
        val staleSnapshot = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        // The row goes terminal between the receiver's read and its conditional write.
        runBlocking { db.occurrenceDao().markTerminal(occurrenceId, OccurrenceStatus.TAKEN, 1L) }
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))

        fire(
            Notifications.ACTION_SNOOZE,
            occurrenceId,
            StaleReadOccurrenceDao(db.occurrenceDao(), staleSnapshot),
        )

        val after = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        assertEquals(OccurrenceStatus.TAKEN, after.status)
        assertNull(after.snoozedUntil)
        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertNull(
            shadowOf(notificationManager).getNotification(Notifications.notificationIdFor(occurrenceId)),
        )
    }

    @Test
    fun undoRevertsATakenOccurrenceAndRearms() {
        val occurrenceId = seed(recurringTask()) {
            occurrence(
                occurrenceDate = today.plusDays(1),
                scheduledAt = System.currentTimeMillis() + 60 * 60 * 1000,
                createdAt = 0L,
            )
        }

        fire(Notifications.ACTION_TAKEN, occurrenceId)
        assertEquals(OccurrenceStatus.TAKEN, statusOf(occurrenceId))
        assertNotNull(shadowOf(notificationManager).getNotification(Notifications.UNDO_NOTIFICATION_ID))
        val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))

        fire(Notifications.ACTION_UNDO, occurrenceId)

        val after = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        assertEquals(OccurrenceStatus.PENDING, after.status)
        assertNull(after.completedAt)
        assertNull(shadowOf(notificationManager).getNotification(Notifications.UNDO_NOTIFICATION_ID))
        assertTrue(
            alarms.scheduledAlarms.any {
                shadowOf(it.operation).requestCode == AlarmScheduler.requestCode(occurrenceId)
            },
        )
    }

    @Test
    fun undoOutsideTheWindowIsANoOp() {
        val completedAt = System.currentTimeMillis() - 2 * Notifications.UNDO_WINDOW_MILLIS
        val occurrenceId = seed(recurringTask()) {
            occurrence(
                occurrenceDate = today.plusDays(1),
                scheduledAt = completedAt,
                status = OccurrenceStatus.TAKEN,
                completedAt = completedAt,
                createdAt = 0L,
            )
        }

        fire(Notifications.ACTION_UNDO, occurrenceId)

        val after = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        assertEquals(OccurrenceStatus.TAKEN, after.status)
        assertEquals(completedAt, after.completedAt)
    }

    @Test
    fun undoTimeoutCancelsTheUndoPrompt() {
        val taskId = runBlocking { db.taskDao().upsert(recurringTask()) }
        val task = runBlocking { db.taskDao().getById(taskId) }!!
        val occurrenceId = runBlocking {
            db.occurrenceDao().insertIgnore(
                occurrence(
                    taskId = taskId,
                    occurrenceDate = today,
                    scheduledAt = 5_000L,
                    createdAt = 0L,
                ),
            )
        }
        val savedOccurrence = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        Notifications.showUndo(context, task, savedOccurrence)
        assertNotNull(shadowOf(notificationManager).getNotification(Notifications.UNDO_NOTIFICATION_ID))

        fire(UndoScheduler.ACTION_UNDO_TIMEOUT, occurrenceId)

        assertNull(shadowOf(notificationManager).getNotification(Notifications.UNDO_NOTIFICATION_ID))
    }

    @Test
    fun anEarlierCompletionsTimeoutDoesNotCancelALaterUndoPrompt() {
        val first = seed(recurringTask(title = "A")) {
            occurrence(
                occurrenceDate = today.plusDays(1),
                scheduledAt = System.currentTimeMillis() + 60 * 60 * 1000,
                createdAt = 0L,
            )
        }
        val second = seed(recurringTask(title = "B")) {
            occurrence(
                occurrenceDate = today.plusDays(1),
                scheduledAt = System.currentTimeMillis() + 60 * 60 * 1000,
                createdAt = 0L,
            )
        }

        fire(Notifications.ACTION_TAKEN, first)
        fire(Notifications.ACTION_TAKEN, second)
        assertEquals(second, Notifications.undoOwner(context))

        // The first occurrence's stale timeout must not clear the second's prompt.
        fire(UndoScheduler.ACTION_UNDO_TIMEOUT, first)
        assertNotNull(shadowOf(notificationManager).getNotification(Notifications.UNDO_NOTIFICATION_ID))

        // The prompt's own timeout still clears it.
        fire(UndoScheduler.ACTION_UNDO_TIMEOUT, second)
        assertNull(shadowOf(notificationManager).getNotification(Notifications.UNDO_NOTIFICATION_ID))
    }

    @Test
    fun undoOutsideTheWindowClearsTheStalePromptAndReportsIt() {
        val completedAt = System.currentTimeMillis() - 2 * Notifications.UNDO_WINDOW_MILLIS
        val occurrenceId = seed(recurringTask()) {
            occurrence(
                occurrenceDate = today.plusDays(1),
                scheduledAt = completedAt,
                status = OccurrenceStatus.TAKEN,
                completedAt = completedAt,
                createdAt = 0L,
            )
        }
        val saved = runBlocking { db.occurrenceDao().getById(occurrenceId) }!!
        val task = runBlocking { db.taskDao().getById(saved.taskId) }!!
        Notifications.showUndo(context, task, saved)
        assertNotNull(shadowOf(notificationManager).getNotification(Notifications.UNDO_NOTIFICATION_ID))

        fire(Notifications.ACTION_UNDO, occurrenceId)
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertNull(shadowOf(notificationManager).getNotification(Notifications.UNDO_NOTIFICATION_ID))
        assertEquals(
            context.getString(R.string.snackbar_undo_expired),
            ShadowToast.getTextOfLatestToast(),
        )
        assertEquals(OccurrenceStatus.TAKEN, statusOf(occurrenceId))
    }

    private fun seed(task: TaskEntity, build: () -> OccurrenceEntity): Long {
        val taskId = runBlocking { db.taskDao().upsert(task) }
        return runBlocking { db.occurrenceDao().insertIgnore(build().copy(taskId = taskId)) }
    }

    private fun fire(action: String, occurrenceId: Long, occurrenceDao: OccurrenceDao? = null) {
        val receiver = NotificationActionReceiver(Dispatchers.Unconfined)
        receiver.occurrenceDaoOverride = occurrenceDao
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .putExtra(Notifications.EXTRA_OCCURRENCE_ID, occurrenceId)
        receiver.onReceive(context, intent)
        runBlocking { withTimeout(10_000) { receiver.lastJob?.join() } }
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
