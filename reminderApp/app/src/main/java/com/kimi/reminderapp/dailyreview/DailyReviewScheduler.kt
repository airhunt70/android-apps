package com.kimi.reminderapp.dailyreview

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object DailyReviewScheduler {
    const val WORK_NAME = "daily_review"

    fun enqueue(context: Context) {
        val request = PeriodicWorkRequest.Builder(
            DailyReviewWorker::class.java,
            24,
            TimeUnit.HOURS,
            1,
            TimeUnit.HOURS,
        ).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }
}
