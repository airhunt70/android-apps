package com.kimi.reminderapp.scheduling

import android.app.AlarmManager
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.notifications.NotificationChannels
import org.junit.Assert.assertEquals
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
class AlarmSchedulerTest {
    private lateinit var context: Application
    private val alarmManager by lazy { context.getSystemService(AlarmManager::class.java) }
    private val alarms by lazy { shadowOf(alarmManager) }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannels.ensure(context)
    }

    @Test
    fun exactAlarmsUseSetAlarmClockSoTheAlertServiceMayStart() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)

        AlarmScheduler(context).scheduleAt(42L, System.currentTimeMillis() + 60_000)

        val alarm = alarms.scheduledAlarms.single()
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)
        // setAlarmClock is the only scheduled form that carries an AlarmClockInfo.
        assertNotNull(alarm.alarmClockInfo)
        assertEquals(AlarmScheduler.requestCode(42L), shadowOf(alarm.operation).requestCode)
    }

    @Test
    @Config(sdk = [36])
    fun disallowedExactAlarmsFallBackToAnInexactAlarmWithoutAShowIntent() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)

        AlarmScheduler(context).scheduleAt(42L, System.currentTimeMillis() + 60_000)

        val alarm = alarms.scheduledAlarms.single()
        assertNull(alarm.alarmClockInfo)
        assertEquals(-1L, alarm.windowLengthMs)
    }

    @Test
    fun aNonSecurityAlarmClockFailureFallsThroughToExactAndAllowWhileIdle() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val scheduler = AlarmScheduler(context)
        scheduler.setAlarmClockOverride = { _, _ -> throw IllegalStateException("clock unavailable") }

        scheduler.scheduleAt(42L, System.currentTimeMillis() + 60_000)

        val alarm = alarms.scheduledAlarms.single()
        assertNull(alarm.alarmClockInfo)
        assertTrue(alarm.allowWhileIdle)
        // setExactAndAllowWhileIdle records a zero window; the inexact form records -1.
        assertEquals(0L, alarm.windowLengthMs)
    }
}
