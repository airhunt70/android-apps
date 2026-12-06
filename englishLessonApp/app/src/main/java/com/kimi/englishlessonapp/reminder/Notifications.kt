@file:Suppress("ObsoleteSdkInt")

package com.kimi.englishlessonapp.reminder

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kimi.englishlessonapp.MainActivity
import com.kimi.englishlessonapp.R

/**
 * Posts the one daily study reminder. It is silent about gating failures: when any gate is closed
 * the caller simply never gets here, and a `SecurityException`/blocked channel returns `false`
 * instead of crashing (SPEC "Reminder" failure row).
 */
object Notifications {
    const val REMINDER_ID = 1001

    /** Extra read by [MainActivity] to land the user on the right tab when the reminder is tapped. */
    const val EXTRA_OPEN_TAB = "com.kimi.englishlessonapp.extra.OPEN_TAB"
    const val TAB_REVIEW = "REVIEW"

    fun permissionGranted(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun notificationsEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    /**
     * Whether enabling the reminder must first ask for `POST_NOTIFICATIONS` (API 33+ and not yet
     * granted). Kept here so the SDK check stays in the one file that suppresses `ObsoleteSdkInt`.
     */
    fun needsPermissionRequest(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissionGranted(context)

    /** Posts the reminder if every gate still passes at post time. Returns whether it was posted. */
    fun showDailyReminder(context: Context): Boolean {
        if (!permissionGranted(context)) return false
        if (!notificationsEnabled(context)) return false
        NotificationChannels.ensure(context)
        if (!NotificationChannels.isEnabled(context, NotificationChannels.REMINDER)) return false
        val notification = NotificationCompat.Builder(context, NotificationChannels.REMINDER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.reminder_title))
            .setContentText(context.getString(R.string.reminder_body))
            .setContentIntent(contentIntent(context))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(REMINDER_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(REMINDER_ID)

    private fun contentIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OPEN_TAB, TAB_REVIEW)
        return PendingIntent.getActivity(
            context,
            REMINDER_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
