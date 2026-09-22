@file:Suppress("ObsoleteSdkInt")

package com.kimi.reminderapp.scheduling

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.kimi.reminderapp.notifications.NotificationChannels
import com.kimi.reminderapp.onboarding.PermissionSnapshot

object Permissions {
    /**
     * Notifications are deliverable only when the app-level toggle is on AND the Reminder channel
     * is not blocked. A channel-disabled user must not drive a silent re-arm loop.
     */
    fun notificationsGranted(context: Context): Boolean =
        notificationsAppEnabled(context) &&
            NotificationChannels.isEnabled(context, NotificationChannels.REMINDER_ALARM)

    /**
     * App-level notification delivery: the Android 13+ runtime permission AND the system's
     * per-app notifications toggle. Distinct from [reminderChannelEnabled] so a user who only
     * disabled the Reminder channel is not misreported as having no notification permission.
     */
    fun notificationsAppEnabled(context: Context): Boolean {
        val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return permissionGranted &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Whether the delivery channel for reminders itself (`reminders_alarm`) is not blocked. */
    fun reminderChannelEnabled(context: Context): Boolean =
        NotificationChannels.isEnabled(context, NotificationChannels.REMINDER_ALARM)

    /** Whether the foreground-service channel (`reminders_alarm_fgs`) is not blocked. */
    fun reminderFgsChannelEnabled(context: Context): Boolean =
        NotificationChannels.isEnabled(context, NotificationChannels.REMINDER_ALARM_FGS)

    /** Ringer is silent or vibrate; informational because the alert uses the alarm stream. */
    fun ringerSilentOrVibrate(context: Context): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        return audio.ringerMode != AudioManager.RINGER_MODE_NORMAL
    }

    /** Alarm stream volume is zero, so an alert would be inaudible. */
    fun alarmVolumeZero(context: Context): Boolean {
        val audio = context.getSystemService(AudioManager::class.java) ?: return false
        return audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0
    }

    fun canScheduleExactAlarms(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
        } else {
            true
        }

    /**
     * Whether a posted full-screen intent may actually take over the screen. On API < 34 the
     * manifest permission is implicitly granted; on API 34+ it is a special access the user can
     * revoke, in which case the notification falls back to a normal heads-up.
     */
    fun canUseFullScreenIntent(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true
        } else {
            true
        }

    fun ignoringBatteryOptimizations(context: Context): Boolean {
        val powerManager = context.getSystemService(PowerManager::class.java) ?: return false
        return powerManager.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun snapshot(context: Context): PermissionSnapshot = PermissionSnapshot(
        notificationsGranted = notificationsAppEnabled(context),
        exactAlarmsAllowed = canScheduleExactAlarms(context),
        batteryOptimizationsIgnored = ignoringBatteryOptimizations(context),
        reminderChannelEnabled = reminderChannelEnabled(context),
        reminderFgsChannelEnabled = reminderFgsChannelEnabled(context),
        fullScreenIntentAllowed = canUseFullScreenIntent(context),
        ringerSilentOrVibrate = ringerSilentOrVibrate(context),
        alarmVolumeZero = alarmVolumeZero(context),
    )

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            launchOrAppDetails(context, appDetailsIntent(context))
            return
        }
        val intent = Intent(
            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            "package:${context.packageName}".toUri(),
        )
        launchOrAppDetails(context, intent)
    }

    fun openBatteryOptimizationSettings(context: Context) {
        launchOrAppDetails(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    /**
     * Opens the app's notification settings. Needed on API < 33 where the runtime permission
     * cannot be requested, so a user who turned notifications off still has a path back.
     */
    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        launchOrAppDetails(context, intent)
    }

    /**
     * Opens the system screen for one notification channel. Falls back to the app's notification
     * settings when the channel screen is unavailable, so the tap is never a no-op.
     */
    @Suppress("InlinedApi")
    fun openChannelSettings(context: Context, channelId: String) {
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            openNotificationSettings(context)
        }
    }

    /** Best-effort route to the system sound settings (Android has no alarm-volume-only screen). */
    fun openSoundSettings(context: Context) {
        launchOrAppDetails(context, Intent(Settings.ACTION_SOUND_SETTINGS))
    }

    /**
     * Opens the system screen for the Android 14+ full-screen-intent special access. On API < 34 the
     * access is implicit and there is nothing to grant, so it opens notification settings instead.
     * A missing destination also falls back to notification settings, never crashing.
     */
    @Suppress("InlinedApi")
    fun openFullScreenIntentSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            openNotificationSettings(context)
            return
        }
        val intent = Intent(
            Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
            "package:${context.packageName}".toUri(),
        )
        if (findActivity(context) == null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            openNotificationSettings(context)
        }
    }

    /**
     * Resolves the hosting Activity through any context wrappers, so a permission-rationale
     * check works whether Compose hands us the Activity or a themed wrapper around it.
     */
    fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    private fun launchOrAppDetails(context: Context, intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            context.startActivity(appDetailsIntent(context))
        }
    }

    private fun appDetailsIntent(context: Context): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        "package:${context.packageName}".toUri(),
    )
}
