package com.kimi.englishlessonapp.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.prefs.PreferencesRepository
import com.kimi.englishlessonapp.prefs.userPreferencesDataStore
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first

/**
 * Fires at the next occurrence of `reminderTime`, posts the reminder when every gate passes, and
 * **reschedules itself** for the following day (SPEC "Daily reminder"). Gating lives in
 * [ReminderPolicy]/[ReminderRunner]; this class only reads system/DB state and wires the effects.
 */
class DailyReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val prefs = PreferencesRepository(context.userPreferencesDataStore).preferences.first()
        NotificationChannels.ensure(context)
        val status = ReminderStatus.read(context, prefs.dailyReminderEnabled, prefs.reminderTime)

        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val database = databaseProvider(context)
        val studiedToday = StudyToday.hasStudiedToday(
            logs = database.overlayDao().getAllReviewLogs(),
            progress = database.overlayDao().getAllProgress(),
            now = now,
            zone = zone,
        )

        ReminderRunner.run(
            inputs = ReminderRunner.Inputs(
                enabled = prefs.dailyReminderEnabled,
                permissionGranted = status.permissionGranted,
                notificationsEnabled = status.notificationsEnabled,
                channelEnabled = status.channelEnabled,
                studiedToday = studiedToday,
                reminderTime = ReminderTime.parse(prefs.reminderTime),
                now = now,
                zone = zone,
            ),
            post = { Notifications.showDailyReminder(context) },
            reschedule = { time -> ReminderScheduler.schedule(context, time, now, zone) },
        )
        return Result.success()
    }

    companion object {
        /**
         * Test seam: production uses the process singleton, tests inject an in-memory database so a
         * robin-hood image is never opened through the on-disk build path.
         */
        @Volatile
        internal var databaseProvider: (Context) -> AppDatabase = { AppDatabase.get(it) }
    }
}
