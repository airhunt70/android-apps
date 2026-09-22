package com.kimi.reminderapp.dailyreview

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.kimi.reminderapp.data.ReviewStore
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.domain.DailyReviewDecision
import com.kimi.reminderapp.notifications.Notifications
import com.kimi.reminderapp.scheduling.ReminderScheduler
import java.time.LocalDate
import java.time.ZoneId

class DailyReviewWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val store = ReviewStore(context)
        val db = AppDatabase.get(context)
        val today = LocalDate.now(zone)

        // Capture overdue/missed counts BEFORE the sweep expires stale past-day rows, then advance
        // the chain (materialize + expire stale rows + re-arm) on every run. This backstop keeps a
        // stopped cross-day chain from stalling when the app was never opened, while a week of
        // missed daily doses still shows up in the review instead of being erased first. Only the
        // review notification is skippable.
        val missed = DailyReviewDecision.snapshotBeforeSweep(
            captureReviewSnapshot = {
                db.occurrenceDao().countOverdueDaily(today) +
                    db.occurrenceDao().countOverdueTodo(now)
            },
            sweepStaleRows = { ReminderScheduler.ensureNextAndRearm(context) },
        )

        if (!DailyReviewDecision.shouldPost(store.lastReviewAt(), now, zone)) {
            return Result.success()
        }

        val done = db.occurrenceDao().countDoneForDate(today)
        val pending = db.occurrenceDao().countPendingForDate(today)
        val openTodo = db.taskDao().countOpenTodo()
        val highlights = (
            db.occurrenceDao().getPendingDailyTitles(today, HIGHLIGHT_LIMIT) +
                db.taskDao().getOpenTodoTitles(HIGHLIGHT_LIMIT)
            ).take(HIGHLIGHT_LIMIT)

        val posted = Notifications.showDailyReview(
            context = context,
            done = done,
            pending = pending,
            openTodo = openTodo,
            overdue = missed,
            highlights = highlights,
        )
        if (posted) store.markReviewed(now)
        return Result.success()
    }

    private companion object {
        const val HIGHLIGHT_LIMIT = 4
    }
}
