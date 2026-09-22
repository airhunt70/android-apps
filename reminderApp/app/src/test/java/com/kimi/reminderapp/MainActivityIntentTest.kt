package com.kimi.reminderapp

import android.app.Application
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.notifications.Notifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class MainActivityIntentTest {
    @Test
    fun editTaskExtraSetsStateAndIsConsumedExactlyOnce() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        val intent = Intent(activity, MainActivity::class.java)
            .putExtra(Notifications.EXTRA_EDIT_TASK_ID, 42L)

        handleIntent(activity, intent)

        assertEquals(1, editTaskRequest(activity))
        assertEquals(42L, editTaskId(activity))
        assertFalse(intent.hasExtra(Notifications.EXTRA_EDIT_TASK_ID))

        handleIntent(activity, intent)

        assertEquals(1, editTaskRequest(activity))
    }

    @Test
    fun expandCheckInExtraSetsStateAndIsConsumedExactlyOnce() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        val intent = Intent(activity, MainActivity::class.java)
            .putExtra(Notifications.EXTRA_EXPAND_CHECK_IN, true)

        handleIntent(activity, intent)

        assertEquals(1, expandCheckInRequest(activity))
        assertFalse(intent.hasExtra(Notifications.EXTRA_EXPAND_CHECK_IN))

        handleIntent(activity, intent)

        assertEquals(1, expandCheckInRequest(activity))
    }

    @Test
    fun missingEditTaskExtraLeavesStateUntouched() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()

        handleIntent(activity, Intent(activity, MainActivity::class.java))

        assertEquals(0, editTaskRequest(activity))
        assertEquals(0, expandCheckInRequest(activity))
        assertNull(editTaskId(activity))
    }

    private fun handleIntent(activity: MainActivity, intent: Intent) {
        val method = MainActivity::class.java.getDeclaredMethod("handleIntent", Intent::class.java)
        method.isAccessible = true
        method.invoke(activity, intent)
    }

    private fun editTaskRequest(activity: MainActivity): Int {
        val method = MainActivity::class.java.getDeclaredMethod("getEditTaskRequest")
        method.isAccessible = true
        return method.invoke(activity) as Int
    }

    private fun editTaskId(activity: MainActivity): Long? {
        val method = MainActivity::class.java.getDeclaredMethod("getEditTaskId")
        method.isAccessible = true
        return method.invoke(activity) as Long?
    }

    private fun expandCheckInRequest(activity: MainActivity): Int {
        val method = MainActivity::class.java.getDeclaredMethod("getExpandCheckInRequest")
        method.isAccessible = true
        return method.invoke(activity) as Int
    }
}
