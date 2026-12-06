package com.kimi.englishlessonapp.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.kimi.englishlessonapp.prefs.UserPreferences
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReminderSchedulerTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    private fun infos(): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(ReminderScheduler.WORK_NAME).get()

    @Test
    fun scheduleEnqueuesExactlyOneUniqueOneShot() {
        ReminderScheduler.schedule(
            context = context,
            time = LocalTime.of(19, 0),
            now = Instant.parse("2026-09-14T08:00:00Z"),
            zone = ZoneId.of("Europe/Warsaw"),
        )

        val infos = infos()
        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.ENQUEUED, infos.first().state)
    }

    @Test
    fun reschedulingReplacesRatherThanDuplicating() {
        ReminderScheduler.schedule(context, LocalTime.of(19, 0))
        ReminderScheduler.schedule(context, LocalTime.of(20, 0))

        assertEquals(1, infos().size)
    }

    @Test
    fun cancelStopsTheChain() {
        ReminderScheduler.schedule(context, LocalTime.of(19, 0))

        ReminderScheduler.cancel(context)

        assertTrue(infos().all { it.state != WorkInfo.State.ENQUEUED })
    }

    @Test
    fun theEnqueuedWorkCarriesTheDelayToTheNextOccurrence() {
        val now = Instant.parse("2026-09-14T08:00:00Z")
        val zone = ZoneId.of("Europe/Warsaw")
        val time = LocalTime.of(19, 0)

        ReminderScheduler.schedule(context, time, now, zone)

        val info = infos().single()
        assertEquals(ReminderTime.delayMillis(now, time, zone), info.initialDelayMillis)
    }

    @Test
    fun refreshRearmsAfterTheSystemGateIsGranted() {
        val prefs = UserPreferences(dailyReminderEnabled = true, reminderTime = "19:00")

        ReminderScheduler.refresh(context, prefs, status(granted = false))
        assertTrue(infos().none { it.state == WorkInfo.State.ENQUEUED })

        ReminderScheduler.refresh(context, prefs, status(granted = true))
        assertTrue(infos().any { it.state == WorkInfo.State.ENQUEUED })
    }

    private fun status(granted: Boolean) = ReminderStatus(
        enabled = true,
        permissionGranted = granted,
        notificationsEnabled = granted,
        channelEnabled = granted,
        nextTrigger = null,
    )
}
