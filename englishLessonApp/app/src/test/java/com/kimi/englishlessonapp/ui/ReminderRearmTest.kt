package com.kimi.englishlessonapp.ui

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.kimi.englishlessonapp.prefs.UserPreferences
import com.kimi.englishlessonapp.reminder.ReminderScheduler
import com.kimi.englishlessonapp.reminder.ReminderStatus
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * F4: the reminder must be re-armed whenever the app returns to STARTED after the system gate is
 * granted. Drives the extracted lifecycle seam with a real scheduler: the first STARTED sees a
 * blocked status (nothing enqueued); after the gate is granted and the lifecycle stops and starts
 * again, the same effect re-schedules the unique work.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class ReminderRearmTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    private class Owner : androidx.lifecycle.LifecycleOwner {
        val registry = androidx.lifecycle.LifecycleRegistry(this)
        override val lifecycle get() = registry
    }

    private fun enqueued(): Boolean =
        WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(ReminderScheduler.WORK_NAME)
            .get()
            .any { it.state == WorkInfo.State.ENQUEUED }

    @Test
    fun returningToStartedRearmsTheReminderOnceTheGateIsGranted() {
        val owner = Owner()
        owner.registry.currentState = androidx.lifecycle.Lifecycle.State.STARTED
        val granted = AtomicBoolean(false)
        val refreshCount = AtomicInteger(0)
        val prefs = UserPreferences(dailyReminderEnabled = true, reminderTime = "19:00")

        compose.setContent {
            ReminderRearmEffect(owner, prefs) {
                refreshCount.incrementAndGet()
                val allowed = granted.get()
                ReminderScheduler.refresh(
                    context,
                    prefs,
                    ReminderStatus(
                        enabled = true,
                        permissionGranted = allowed,
                        notificationsEnabled = allowed,
                        channelEnabled = allowed,
                        nextTrigger = null,
                    ),
                )
            }
        }

        compose.waitForIdle()
        assertEquals(1, refreshCount.get())
        assertTrue(!enqueued())

        compose.runOnIdle {
            granted.set(true)
            owner.registry.currentState = androidx.lifecycle.Lifecycle.State.CREATED
        }
        compose.runOnIdle {
            owner.registry.currentState = androidx.lifecycle.Lifecycle.State.STARTED
        }

        compose.waitUntil(5_000) { refreshCount.get() >= 2 }
        compose.waitUntil(5_000) { enqueued() }
    }
}
