package com.kimi.englishlessonapp.reminder

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderPolicyTest {

    @Test
    fun disabledNeverSchedulesOrPosts() {
        val decision = ReminderPolicy.decide(
            enabled = false,
            permissionGranted = true,
            notificationsEnabled = true,
            channelEnabled = true,
            studiedToday = false,
        )
        assertFalse(decision.post)
        assertFalse(decision.reschedule)
    }

    @Test
    fun aClosedPermissionOrChannelGateBlocksScheduling() {
        assertTrue(!ReminderPolicy.canSchedule(true, false, true, true))
        assertTrue(!ReminderPolicy.canSchedule(true, true, false, true))
        assertTrue(!ReminderPolicy.canSchedule(true, true, true, false))
        assertTrue(ReminderPolicy.canSchedule(true, true, true, true))
    }

    @Test
    fun alreadyStudiedSkipsThePostButStillReschedules() {
        val decision = ReminderPolicy.decide(
            enabled = true,
            permissionGranted = true,
            notificationsEnabled = true,
            channelEnabled = true,
            studiedToday = true,
        )
        assertFalse(decision.post)
        assertTrue(decision.reschedule)
    }

    @Test
    fun anOpenGateWithNoStudyPostsAndReschedules() {
        val decision = ReminderPolicy.decide(
            enabled = true,
            permissionGranted = true,
            notificationsEnabled = true,
            channelEnabled = true,
            studiedToday = false,
        )
        assertTrue(decision.post)
        assertTrue(decision.reschedule)
    }
}
