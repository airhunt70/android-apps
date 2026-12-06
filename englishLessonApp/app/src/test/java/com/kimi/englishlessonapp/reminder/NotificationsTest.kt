package com.kimi.englishlessonapp.reminder

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowNotificationManager

@RunWith(AndroidJUnit4::class)
class NotificationsTest {
    private lateinit var context: Context
    private lateinit var manager: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Shadows.shadowOf(ApplicationProvider.getApplicationContext<Application>())
                .grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun shadow(): ShadowNotificationManager = Shadows.shadowOf(manager)

    @Test
    fun ensureCreatesAnEnabledReminderChannel() {
        NotificationChannels.ensure(context)

        assertTrue(NotificationChannels.isEnabled(context, NotificationChannels.REMINDER))
    }

    @Test
    fun postingShowsTheReminderWhenGatesAreOpen() {
        val posted = Notifications.showDailyReminder(context)

        assertTrue(posted)
        assertEquals(1, shadow().size())
    }

    @Test
    fun aChannelDisabledByTheUserBlocksThePost() {
        manager.createNotificationChannel(
            NotificationChannel(
                NotificationChannels.REMINDER,
                "blocked",
                NotificationManager.IMPORTANCE_NONE,
            ),
        )

        val posted = Notifications.showDailyReminder(context)

        assertFalse(posted)
        assertEquals(0, shadow().size())
    }

    @Test
    fun cancelRemovesTheReminder() {
        Notifications.showDailyReminder(context)
        Notifications.cancel(context)

        assertEquals(0, shadow().size())
    }
}
