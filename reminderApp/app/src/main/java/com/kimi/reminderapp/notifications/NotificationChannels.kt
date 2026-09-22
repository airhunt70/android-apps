package com.kimi.reminderapp.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentResolver
import android.content.Context
import android.media.AudioAttributes
import android.net.Uri
import androidx.core.net.toUri
import com.kimi.reminderapp.R

object NotificationChannels {
    // A new id so the bundled ~5s alarm actually sounds after an upgrade: a channel's sound is
    // immutable once created, so the pre-alarm "reminders" channel cannot gain a sound.
    const val REMINDER_ALARM = "reminders_alarm"

    // The foreground-service path owns the audio (a bounded ~2 minute ringtone), so its
    // persistent notification must stay silent to avoid double-playing.
    const val REMINDER_ALARM_FGS = "reminders_alarm_fgs"

    // The short "Done - Undo" prompt after Taken/Skip is low importance and silent.
    const val REMINDER_UNDO = "reminders_undo"
    const val DAILY_REVIEW = "daily_review"

    private const val LEGACY_REMINDER = "reminders"

    /**
     * Whether a channel exists and is not blocked. A user can disable a single channel while
     * keeping notifications enabled app-wide; in that case there is nothing to deliver, so the
     * caller must not keep a silent wake-up chain alive.
     */
    fun isEnabled(context: Context, channelId: String): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return true
        val channel = manager.getNotificationChannel(channelId) ?: return true
        return channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    @Synchronized
    fun ensure(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val sound = reminderAlarmUri(context)
        val existing = manager.getNotificationChannel(REMINDER_ALARM)
        if (isNumericResourceSound(existing?.sound, context.packageName)) {
            // A channel created before the URI was made resource-name based stored the numeric
            // R.raw id, which is not stable across updates. Its sound is immutable, so recreate
            // only that channel. A null/custom sound (user silenced or chose one) is left alone.
            manager.deleteNotificationChannel(REMINDER_ALARM)
        }
        val reminder = NotificationChannel(
            REMINDER_ALARM,
            context.getString(R.string.notification_channel_reminders_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notification_channel_reminders_desc)
            setSound(sound, reminderAlarmAudioAttributes())
        }
        val reminderFgs = NotificationChannel(
            REMINDER_ALARM_FGS,
            context.getString(R.string.notification_channel_reminders_fgs_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notification_channel_reminders_fgs_desc)
            setSound(null, null)
        }
        val undo = NotificationChannel(
            REMINDER_UNDO,
            context.getString(R.string.notification_channel_undo_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notification_channel_undo_desc)
            setSound(null, null)
        }
        val dailyReview = NotificationChannel(
            DAILY_REVIEW,
            context.getString(R.string.notification_channel_daily_review_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_channel_daily_review_desc)
        }
        manager.createNotificationChannels(listOf(reminder, reminderFgs, undo, dailyReview))
        // Retire the pre-alarm channel so Settings does not show a second, silent "Reminders".
        manager.deleteNotificationChannel(LEGACY_REMINDER)
    }

    fun reminderAlarmUri(context: Context): Uri {
        // Stable, update-proof form: android.resource://<pkg>/raw/reminder_alarm. The numeric
        // R.raw id is not stable across installs and must never be persisted in the channel.
        val path = context.resources.getResourceName(R.raw.reminder_alarm).substringAfter(':')
        return "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/$path".toUri()
    }

    private fun isNumericResourceSound(sound: Uri?, packageName: String): Boolean {
        if (sound == null) return false
        if (sound.scheme != ContentResolver.SCHEME_ANDROID_RESOURCE) return false
        if (sound.authority != packageName) return false
        val segment = sound.lastPathSegment ?: return false
        return segment.isNotEmpty() && segment.all { it.isDigit() }
    }

    private fun reminderAlarmAudioAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
}
