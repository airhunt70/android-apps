package com.kimi.englishlessonapp.reminder

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.kimi.englishlessonapp.prefs.UserPreferences
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Schedules the **one-shot, self-rescheduling** daily reminder (SPEC prefers this over a periodic
 * request so it fires at the user's chosen clock time, not 24h after install). WorkManager is
 * inexact under Doze, so firing within ~1h is accepted.
 */
object ReminderScheduler {
    const val WORK_NAME = "daily_lesson_reminder"

    fun schedule(
        context: Context,
        time: LocalTime,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ) {
        val request = OneTimeWorkRequestBuilder<DailyReminderWorker>()
            .setInitialDelay(ReminderTime.delayMillis(now, time, zone), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    /** Brings the scheduled work in line with the current preference and system gates. */
    fun refresh(context: Context, prefs: UserPreferences, status: ReminderStatus) {
        val allowed = ReminderPolicy.canSchedule(
            enabled = prefs.dailyReminderEnabled,
            permissionGranted = status.permissionGranted,
            notificationsEnabled = status.notificationsEnabled,
            channelEnabled = status.channelEnabled,
        )
        if (allowed) schedule(context, ReminderTime.parse(prefs.reminderTime)) else cancel(context)
    }
}
