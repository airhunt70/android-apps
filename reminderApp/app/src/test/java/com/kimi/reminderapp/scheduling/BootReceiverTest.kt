package com.kimi.reminderapp.scheduling

import android.app.AlarmManager
import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootReceiverTest {
    @Test
    fun handlesExactAlarmPermissionGrant() {
        assertTrue(
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED in
                BootReceiver.HANDLED_ACTIONS,
        )
    }

    @Test
    fun handlesBootAndClockChanges() {
        assertTrue(Intent.ACTION_BOOT_COMPLETED in BootReceiver.HANDLED_ACTIONS)
        assertTrue(Intent.ACTION_TIMEZONE_CHANGED in BootReceiver.HANDLED_ACTIONS)
    }

    @Test
    fun ignoresUnrelatedActions() {
        assertFalse("android.intent.action.SOME_UNRELATED" in BootReceiver.HANDLED_ACTIONS)
    }
}
