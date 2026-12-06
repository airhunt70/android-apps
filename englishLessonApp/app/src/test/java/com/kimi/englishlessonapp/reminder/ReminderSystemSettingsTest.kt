package com.kimi.englishlessonapp.reminder

import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderSystemSettingsTest {

    @Test
    fun aBlockedPermissionRoutesToTheAppNotificationsScreen() {
        assertEquals(
            ReminderSettingsRoute.APP,
            ReminderSystemSettings.routeFor(permissionGranted = false, notificationsEnabled = true, channelEnabled = true),
        )
        assertEquals(
            ReminderSettingsRoute.APP,
            ReminderSystemSettings.routeFor(permissionGranted = true, notificationsEnabled = false, channelEnabled = true),
        )
    }

    @Test
    fun aBlockedChannelRoutesToTheChannelScreen() {
        assertEquals(
            ReminderSettingsRoute.CHANNEL,
            ReminderSystemSettings.routeFor(permissionGranted = true, notificationsEnabled = true, channelEnabled = false),
        )
    }

    @Test
    fun anOpenGateStillHasAUsableRoute() {
        assertEquals(
            ReminderSettingsRoute.APP,
            ReminderSystemSettings.routeFor(permissionGranted = true, notificationsEnabled = true, channelEnabled = true),
        )
    }
}
