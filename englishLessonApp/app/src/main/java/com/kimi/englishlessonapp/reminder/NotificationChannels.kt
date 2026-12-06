package com.kimi.englishlessonapp.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.kimi.englishlessonapp.R

/** The single daily-reminder notification channel (SPEC "Daily reminder"). */
object NotificationChannels {
    const val REMINDER = "daily_reminder"

    /** Creates the channel if needed; safe to call repeatedly. */
    fun ensure(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(REMINDER) != null) return
        val channel = NotificationChannel(
            REMINDER,
            context.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.reminder_channel_description)
        }
        manager.createNotificationChannel(channel)
    }

    /** A user can disable a single channel while notifications stay on app-wide. */
    fun isEnabled(context: Context, channelId: String = REMINDER): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return true
        val channel = manager.getNotificationChannel(channelId) ?: return true
        return channel.importance != NotificationManager.IMPORTANCE_NONE
    }
}
