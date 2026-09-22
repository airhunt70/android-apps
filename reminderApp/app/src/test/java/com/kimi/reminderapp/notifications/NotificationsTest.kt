package com.kimi.reminderapp.notifications

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.Manifest
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.ListKind
import com.kimi.reminderapp.data.local.NagPolicy
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.data.local.ScheduleType
import com.kimi.reminderapp.data.local.TaskEntity
import com.kimi.reminderapp.resetAppDatabase
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class NotificationsTest {
    private lateinit var context: Application
    private lateinit var db: AppDatabase

    private val notificationManager by lazy {
        context.getSystemService(NotificationManager::class.java)
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannels.ensure(context)
        resetAppDatabase(context)
        db = AppDatabase.get(context)
    }

    @After
    fun tearDown() {
        resetAppDatabase(context)
    }

    @Test
    fun testAlertPostsOnTheReminderChannelWithItsOwnFixedId() {
        val posted = Notifications.showTestAlert(context)

        assertTrue(posted)
        val notification = shadowOf(notificationManager).getNotification(
            Notifications.TEST_NOTIFICATION_ID,
        )
        assertEquals(NotificationChannels.REMINDER_ALARM, notification.channelId)
    }

    @Test
    fun testAlertWritesNothingToTheDatabase() = runBlocking {
        Notifications.showTestAlert(context)

        assertEquals(0, db.taskDao().count())
        assertTrue(db.occurrenceDao().getPending().isEmpty())
    }

    @Test
    fun testAlertDegradesWhenNotificationsAreBlocked() {
        shadowOf(notificationManager).setNotificationsEnabled(false)

        assertFalse(Notifications.showTestAlert(context))
        assertNull(shadowOf(notificationManager).getNotification(Notifications.TEST_NOTIFICATION_ID))
    }

    @Test
    fun testAlertIdCannotCollideWithOtherFixedPrompts() {
        assertTrue(Notifications.TEST_NOTIFICATION_ID < 0)
        assertFalse(
            Notifications.TEST_NOTIFICATION_ID in
                listOf(Notifications.DAILY_REVIEW_ID, Notifications.UNDO_NOTIFICATION_ID),
        )
    }

    @Test
    @Config(qualifiers = "pl")
    fun snoozeBodyFollowsTheDeviceLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("pl"))
            val task = TaskEntity(
                id = 7,
                title = "Witamina D",
                listKind = ListKind.DAILY,
                scheduleType = ScheduleType.RECURRING,
                nagPolicy = NagPolicy.REPEAT_UNTIL_DONE,
                repeatIntervalMinutes = 120,
                createdAt = 0,
            )
            val occurrence = OccurrenceEntity(
                id = 42,
                taskId = 7,
                occurrenceDate = LocalDate.of(2026, 9, 13),
                scheduledAt = 0,
                status = OccurrenceStatus.PENDING,
                createdAt = 0,
            )
            val snoozedUntil = LocalDate.of(2026, 9, 13).atTime(14, 30)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

            Notifications.showSnoozed(context, task, occurrence, snoozedUntil)

            val notification = shadowOf(notificationManager)
                .getNotification(Notifications.notificationIdFor(occurrence.id))
            assertEquals(
                "Drzemka do 14:30",
                notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString(),
            )
        } finally {
            Locale.setDefault(previous)
        }
    }
}
