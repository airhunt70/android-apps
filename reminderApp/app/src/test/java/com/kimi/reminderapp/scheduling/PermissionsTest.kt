package com.kimi.reminderapp.scheduling

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.view.ContextThemeWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.notifications.NotificationChannels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class PermissionsTest {
    @Test
    fun findActivityUnwrapsThemedContexts() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        val wrapper = ContextThemeWrapper(activity, activity.theme)

        assertSame(activity, Permissions.findActivity(activity))
        assertSame(activity, Permissions.findActivity(wrapper))
    }

    @Test
    fun findActivityIsNullForANonActivityContext() {
        assertNull(Permissions.findActivity(ApplicationProvider.getApplicationContext()))
    }

    @Test
    fun fullScreenIntentStatusIsApiGated() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val platform = context.getSystemService(NotificationManager::class.java)
                ?.canUseFullScreenIntent() == true
            assertEquals(platform, Permissions.canUseFullScreenIntent(context))
        } else {
            assertTrue(Permissions.canUseFullScreenIntent(context))
        }
    }

    @Test
    fun openFullScreenIntentSettingsRoutesPerApi() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()

        Permissions.openFullScreenIntentSettings(activity)
        val started = shadowOf(activity).nextStartedActivity

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            assertEquals(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, started?.action)
            assertEquals("package:${activity.packageName}", started?.dataString)
        } else {
            assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, started?.action)
            assertEquals(
                activity.packageName,
                started?.getStringExtra(Settings.EXTRA_APP_PACKAGE),
            )
        }
    }

    @Test
    fun openChannelSettingsTargetsTheChannelScreen() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()

        Permissions.openChannelSettings(activity, NotificationChannels.REMINDER_ALARM)
        val started = shadowOf(activity).nextStartedActivity

        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, started?.action)
        assertEquals(activity.packageName, started?.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals(
            NotificationChannels.REMINDER_ALARM,
            started?.getStringExtra(Settings.EXTRA_CHANNEL_ID),
        )
    }

    @Test
    fun openSoundSettingsTargetsTheSoundScreen() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()

        Permissions.openSoundSettings(activity)

        assertEquals(Settings.ACTION_SOUND_SETTINGS, shadowOf(activity).nextStartedActivity?.action)
    }

    @Test
    fun appNotificationsToggleIsReadFromTheSystem() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.getSystemService(NotificationManager::class.java)
        shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        shadowOf(manager).setNotificationsEnabled(true)
        assertTrue(Permissions.notificationsAppEnabled(context))

        shadowOf(manager).setNotificationsEnabled(false)
        assertFalse(Permissions.notificationsAppEnabled(context))
    }

    @Test
    fun reminderChannelEnabledReflectsChannelImportance() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NotificationChannels.ensure(context)
        assertTrue(Permissions.reminderChannelEnabled(context))

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                NotificationChannels.REMINDER_ALARM,
                "Reminders",
                NotificationManager.IMPORTANCE_NONE,
            ),
        )

        assertFalse(Permissions.reminderChannelEnabled(context))
    }

    @Test
    fun fgsChannelIsCheckedIndependentlyOfTheReminderChannel() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NotificationChannels.ensure(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                NotificationChannels.REMINDER_ALARM_FGS,
                "Ringing",
                NotificationManager.IMPORTANCE_NONE,
            ),
        )

        assertTrue(Permissions.reminderChannelEnabled(context))
        assertFalse(Permissions.reminderFgsChannelEnabled(context))
    }

    @Test
    fun alarmVolumeZeroReadsTheAlarmStream() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audio = context.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)

        audio.setStreamVolume(AudioManager.STREAM_ALARM, 0, 0)
        assertTrue(Permissions.alarmVolumeZero(context))

        audio.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
        assertFalse(Permissions.alarmVolumeZero(context))
    }

    @Test
    fun ringerSilentOrVibrateReadsRingerMode() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val audio = context.getSystemService(AudioManager::class.java)

        audio.ringerMode = AudioManager.RINGER_MODE_NORMAL
        assertFalse(Permissions.ringerSilentOrVibrate(context))

        audio.ringerMode = AudioManager.RINGER_MODE_VIBRATE
        assertTrue(Permissions.ringerSilentOrVibrate(context))
    }
}
