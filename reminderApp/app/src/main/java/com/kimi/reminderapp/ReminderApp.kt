@file:Suppress("ObsoleteSdkInt")

package com.kimi.reminderapp

import android.app.AlarmManager
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.Log
import com.kimi.reminderapp.dailyreview.DailyReviewScheduler
import com.kimi.reminderapp.data.DemoSeed
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.notifications.NotificationChannels
import com.kimi.reminderapp.scheduling.ReminderScheduler
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ReminderApp : Application() {
    private var exactAlarmPermissionReceiver: BroadcastReceiver? = null

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensure(this)
        DailyReviewScheduler.enqueue(this)
        registerExactAlarmPermissionReceiver()
        CoroutineScope(Dispatchers.IO + CoroutineExceptionHandler { _, error ->
            Log.e(TAG, "Startup initialization failed", error)
        }).launch {
            try {
                if (isDebuggable()) DemoSeed.seedIfEmpty(AppDatabase.get(applicationContext))
                ReminderScheduler.ensureNextAndRearm(applicationContext)
            } catch (e: Exception) {
                // A failed migration or low-storage error must not crash-loop the app; scheduling
                // is rebuilt on the next start/resume or daily review.
                Log.e(TAG, "Database setup or re-arm failed", e)
            }
        }
    }

    private fun registerExactAlarmPermissionReceiver() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                // This broadcast fires only when exact-alarm access is GRANTED. Revocation has no
                // reliable broadcast, so a revoke is picked up on the next start/resume or daily
                // review (a blind window of up to ~24h).
                CoroutineScope(Dispatchers.IO + CoroutineExceptionHandler { _, error ->
                    Log.e(TAG, "Re-arm after exact-alarm permission change failed", error)
                }).launch {
                    ReminderScheduler.ensureNextAndRearm(applicationContext)
                }
            }
        }
        val filter = IntentFilter(
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(receiver, filter)
        }
        exactAlarmPermissionReceiver = receiver
    }

    private fun isDebuggable(): Boolean =
        applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private companion object {
        const val TAG = "ReminderApp"
    }
}
