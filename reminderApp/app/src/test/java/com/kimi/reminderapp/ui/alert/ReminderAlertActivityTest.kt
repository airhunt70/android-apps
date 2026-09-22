package com.kimi.reminderapp.ui.alert

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.notifications.Notifications
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
@Suppress("DEPRECATION")
class ReminderAlertActivityTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun alertActivityTakesOverTheLockScreen() {
        val intent = Intent(context, ReminderAlertActivity::class.java)
            .putExtra(Notifications.EXTRA_OCCURRENCE_ID, -1L)

        val activity = Robolectric.buildActivity(ReminderAlertActivity::class.java, intent)
            .create()
            .get()

        val flags = activity.window.attributes.flags
        assertTrue(flags and WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED != 0)
        assertTrue(flags and WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON != 0)
    }

    @Test
    fun alertActivityIsNotExported() {
        val info = context.packageManager.getActivityInfo(
            ComponentName(context, ReminderAlertActivity::class.java),
            0,
        )

        assertFalse(info.exported)
    }
}
