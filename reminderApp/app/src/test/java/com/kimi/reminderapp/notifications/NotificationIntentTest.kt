package com.kimi.reminderapp.notifications

import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.media.AudioAttributes
import androidx.core.app.NotificationCompat
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.MainActivity
import com.kimi.reminderapp.R
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.recurringTask
import com.kimi.reminderapp.scheduling.AlarmScheduler
import com.kimi.reminderapp.ui.alert.ReminderAlertActivity
import java.lang.reflect.Modifier
import java.time.LocalDate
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
@Suppress("DEPRECATION")
class NotificationIntentTest {
    private lateinit var context: Application
    private val notificationManager by lazy {
        context.getSystemService(NotificationManager::class.java)
    }
    private val alarmManager by lazy { context.getSystemService(AlarmManager::class.java) }
    private val occurrence = OccurrenceEntity(
        id = 42L,
        taskId = 1L,
        occurrenceDate = LocalDate.of(2026, 9, 12),
        scheduledAt = 1_000L,
        createdAt = 0L,
    )
    private val task = recurringTask(id = 1L, title = "Med")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannels.ensure(context)
    }

    @Test
    fun reminderHasTakenAndSnoozeReceiverActionsAndSkipRoutesThroughConfirmation() {
        Notifications.showReminder(context, task, occurrence)

        val id = Notifications.notificationIdFor(occurrence.id)
        val notification = shadowOf(notificationManager).getNotification(id)
        assertNotNull(notification)

        val content = shadowOf(notification!!.contentIntent)
        assertEquals(MainActivity::class.java.name, content.savedIntent.component!!.className)
        assertEquals(
            task.id,
            content.savedIntent.getLongExtra(Notifications.EXTRA_EDIT_TASK_ID, -1L),
        )
        assertEquals(3, notification.actions.size)
        // Taken and Snooze stay direct receiver actions.
        val receiverActions = listOf(notification.actions[0], notification.actions[2])
        receiverActions.forEach {
            assertEquals(
                NotificationActionReceiver::class.java.name,
                shadowOf(it.actionIntent).savedIntent.component!!.className,
            )
        }
        // Skip must go through the alert screen to be explicitly confirmed.
        val skip = shadowOf(notification.actions[1].actionIntent)
        assertEquals(
            ReminderAlertActivity::class.java.name,
            skip.savedIntent.component!!.className,
        )
        assertTrue(skip.savedIntent.getBooleanExtra(Notifications.EXTRA_CONFIRM_SKIP, false))
        assertEquals(NotificationChannels.REMINDER_ALARM, notification.channelId)
        assertEquals(NotificationCompat.CATEGORY_REMINDER, notification.category)
        assertEquals(Notification.PRIORITY_HIGH, notification.priority)

        // Full-screen alert intent is attached on API < 34 and on 34+ when special access is held.
        val fullScreen = notification.fullScreenIntent
        if (com.kimi.reminderapp.scheduling.Permissions.canUseFullScreenIntent(context)) {
            assertNotNull(fullScreen)
            assertEquals(
                ReminderAlertActivity::class.java.name,
                shadowOf(fullScreen!!).savedIntent.component!!.className,
            )
        }

        val requestCodes = listOf(content.requestCode) +
            notification.actions.map { shadowOf(it.actionIntent).requestCode }
        assertEquals(requestCodes.size, requestCodes.toSet().size)
    }

    @Test
    fun foregroundAlertUsesTheSilentFgsChannelAndPersists() {
        val notification = Notifications.foregroundAlert(context, task, occurrence)

        assertNotNull(notification)
        assertEquals(NotificationChannels.REMINDER_ALARM_FGS, notification!!.channelId)
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals(Notification.PRIORITY_HIGH, notification.priority)
        assertNull(
            notificationManager.getNotificationChannel(NotificationChannels.REMINDER_ALARM_FGS)?.sound,
        )
    }

    @Test
    fun undoPromptIsLowImportanceAndCarriesAnUndoAction() {
        Notifications.showUndo(context, task, occurrence)

        val notification = shadowOf(notificationManager)
            .getNotification(Notifications.UNDO_NOTIFICATION_ID)
        assertNotNull(notification)
        assertEquals(NotificationChannels.REMINDER_UNDO, notification!!.channelId)
        assertEquals(Notification.PRIORITY_LOW, notification.priority)
        assertEquals(1, notification.actions.size)
        val undo = shadowOf(notification.actions[0].actionIntent)
        assertEquals(
            NotificationActionReceiver::class.java.name,
            undo.savedIntent.component!!.className,
        )
        assertEquals(Notifications.ACTION_UNDO, undo.savedIntent.action)
    }

    @Test
    fun reminderChannelIsHighImportanceWithAnAlarmSoundAndRetiresTheLegacyChannel() {
        val channel = notificationManager.getNotificationChannel(NotificationChannels.REMINDER_ALARM)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel!!.importance)
        assertNotNull(channel.sound)
        assertEquals(NotificationChannels.reminderAlarmUri(context), channel.sound)
        // Name-based URI: the numeric R.raw id must never be persisted in the channel.
        assertEquals(
            "android.resource://${context.packageName}/raw/reminder_alarm",
            channel.sound.toString(),
        )
        assertEquals(AudioAttributes.USAGE_ALARM, channel.audioAttributes.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_SONIFICATION, channel.audioAttributes.contentType)

        assertNull(notificationManager.getNotificationChannel("reminders"))
    }

    @Test
    fun ensureMigratesANumericResourceSoundChannelToTheNameBasedUri() {
        notificationManager.deleteNotificationChannel(NotificationChannels.REMINDER_ALARM)
        val numeric = android.app.NotificationChannel(
            NotificationChannels.REMINDER_ALARM,
            "old",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            setSound(
                "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/${R.raw.reminder_alarm}"
                    .toUri(),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
            )
        }
        notificationManager.createNotificationChannel(numeric)

        NotificationChannels.ensure(context)

        val channel = notificationManager.getNotificationChannel(NotificationChannels.REMINDER_ALARM)
        assertNotNull(channel)
        assertEquals(
            "android.resource://${context.packageName}/raw/reminder_alarm",
            channel!!.sound.toString(),
        )
    }

    @Test
    fun dailyReviewPublicVersionUsesTheDailyReviewChannelAndRedactedText() {
        val posted = Notifications.showDailyReview(
            context = context,
            done = 1,
            pending = 2,
            openTodo = 0,
            overdue = 0,
            highlights = emptyList(),
        )

        assertTrue(posted)
        val notification = shadowOf(notificationManager).getNotification(Notifications.DAILY_REVIEW_ID)
        assertNotNull(notification)
        assertEquals(NotificationChannels.DAILY_REVIEW, notification!!.channelId)
        val publicVersion = notification.publicVersion
        assertNotNull(publicVersion)
        assertEquals(NotificationChannels.DAILY_REVIEW, publicVersion!!.channelId)
    }

    @Test
    fun repostingTheSameReminderReplacesItAndKeepsRequestCodesStable() {
        Notifications.showReminder(context, task, occurrence)
        val first = shadowOf(notificationManager)
            .getNotification(Notifications.notificationIdFor(occurrence.id))!!
        val firstCodes = listOf(shadowOf(first.contentIntent).requestCode) +
            first.actions.map { shadowOf(it.actionIntent).requestCode }

        Notifications.showReminder(context, task, occurrence)

        assertEquals(1, shadowOf(notificationManager).size())
        val second = shadowOf(notificationManager)
            .getNotification(Notifications.notificationIdFor(occurrence.id))!!
        val secondCodes = listOf(shadowOf(second.contentIntent).requestCode) +
            second.actions.map { shadowOf(it.actionIntent).requestCode }
        assertEquals(firstCodes, secondCodes)
    }

    @Test
    fun alarmRequestCodeIsSeparateFromNotificationRequestCodes() {
        Notifications.showReminder(context, task, occurrence)
        val notification = shadowOf(notificationManager)
            .getNotification(Notifications.notificationIdFor(occurrence.id))!!
        val notificationCodes = listOf(shadowOf(notification.contentIntent).requestCode) +
            notification.actions.map { shadowOf(it.actionIntent).requestCode }

        AlarmScheduler(context).scheduleAt(occurrence.id, 5_000L)

        val alarm = shadowOf(alarmManager).scheduledAlarms.single()
        assertEquals(AlarmScheduler.requestCode(occurrence.id), shadowOf(alarm.operation).requestCode)
        assertTrue(shadowOf(alarm.operation).isBroadcast)
        assertFalse(shadowOf(alarm.operation).requestCode in notificationCodes)
    }

    @Test
    fun ensureIsSynchronizedAgainstConcurrentChannelRecreation() {
        val method = NotificationChannels::class.java
            .getDeclaredMethod("ensure", Context::class.java)
        assertTrue(Modifier.isSynchronized(method.modifiers))
    }

    @Test
    fun snoozeConfirmationIsSilentAndReusesTheReminderId() {
        Notifications.showSnoozed(context, task, occurrence, snoozedUntil = 9_000L)

        val id = Notifications.notificationIdFor(occurrence.id)
        val notification = shadowOf(notificationManager).getNotification(id)
        assertNotNull(notification)
        assertEquals(Notification.PRIORITY_LOW, notification!!.priority)
        assertTrue(notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertNull(notification.sound)
    }
}
