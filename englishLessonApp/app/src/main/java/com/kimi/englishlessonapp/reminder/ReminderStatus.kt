package com.kimi.englishlessonapp.reminder

import android.content.Context
import android.content.Intent
import android.provider.Settings
import java.time.Instant
import java.time.ZoneId

/**
 * The honest, real status of the reminder for Settings (SPEC: show the real status and route to the
 * exact system screen). Nothing is derived from what we *wanted* to schedule — every field is read
 * back from the system.
 */
data class ReminderStatus(
    val enabled: Boolean,
    val permissionGranted: Boolean,
    val notificationsEnabled: Boolean,
    val channelEnabled: Boolean,
    val nextTrigger: Instant?,
) {
    val schedulable: Boolean
        get() = ReminderPolicy.canSchedule(enabled, permissionGranted, notificationsEnabled, channelEnabled)

    companion object {
        fun read(context: Context, enabled: Boolean, reminderTime: String): ReminderStatus {
            NotificationChannels.ensure(context)
            val permission = Notifications.permissionGranted(context)
            val notifications = Notifications.notificationsEnabled(context)
            val channel = NotificationChannels.isEnabled(context, NotificationChannels.REMINDER)
            val canSchedule = ReminderPolicy.canSchedule(enabled, permission, notifications, channel)
            val next = if (canSchedule) {
                ReminderTime.nextTrigger(Instant.now(), ReminderTime.parse(reminderTime), ZoneId.systemDefault())
            } else {
                null
            }
            return ReminderStatus(enabled, permission, notifications, channel, next)
        }
    }
}

/** Which system screen can unblock the reminder. */
enum class ReminderSettingsRoute { APP, CHANNEL }

/** Routes to the exact system screen for the blocked gate: the app (permission) or the channel. */
object ReminderSystemSettings {

    fun appNotificationSettings(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    fun channelSettings(context: Context): Intent =
        Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, NotificationChannels.REMINDER)

    /**
     * A blocked permission/app-wide toggle routes to the app notifications screen; otherwise a
     * channel-only block routes to that channel's screen.
     */
    fun routeFor(
        permissionGranted: Boolean,
        notificationsEnabled: Boolean,
        channelEnabled: Boolean,
    ): ReminderSettingsRoute = when {
        !permissionGranted || !notificationsEnabled -> ReminderSettingsRoute.APP
        !channelEnabled -> ReminderSettingsRoute.CHANNEL
        else -> ReminderSettingsRoute.APP
    }

    /** The most specific screen that can unblock the reminder right now. */
    fun route(context: Context, status: ReminderStatus): Intent =
        when (routeFor(status.permissionGranted, status.notificationsEnabled, status.channelEnabled)) {
            ReminderSettingsRoute.APP -> appNotificationSettings(context)
            ReminderSettingsRoute.CHANNEL -> channelSettings(context)
        }
}
