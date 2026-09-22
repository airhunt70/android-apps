@file:Suppress("ObsoleteSdkInt")

package com.kimi.reminderapp.notifications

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
import androidx.core.content.edit
import com.kimi.reminderapp.MainActivity
import com.kimi.reminderapp.R
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.TaskEntity
import com.kimi.reminderapp.scheduling.Permissions
import com.kimi.reminderapp.ui.alert.ReminderAlertActivity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object Notifications {
    const val ACTION_TAKEN = "com.kimi.reminderapp.action.TAKEN"
    const val ACTION_SKIP = "com.kimi.reminderapp.action.SKIP"
    const val ACTION_SNOOZE = "com.kimi.reminderapp.action.SNOOZE"
    const val ACTION_UNDO = "com.kimi.reminderapp.action.UNDO"
    const val EXTRA_OCCURRENCE_ID = "com.kimi.reminderapp.extra.OCCURRENCE_ID"
    const val EXTRA_TASK_ID = "com.kimi.reminderapp.extra.TASK_ID"
    const val EXTRA_TASK_TITLE = "com.kimi.reminderapp.extra.TASK_TITLE"
    const val EXTRA_CONFIRM_SKIP = "com.kimi.reminderapp.extra.CONFIRM_SKIP"
    const val EXTRA_EXPAND_CHECK_IN = "com.kimi.reminderapp.extra.EXPAND_CHECK_IN"
    const val EXTRA_EDIT_TASK_ID = "com.kimi.reminderapp.extra.EDIT_TASK_ID"

    const val DAILY_REVIEW_ID = -1
    const val UNDO_NOTIFICATION_ID = -2

    // Own fixed id so a Test alert can never be confused with the review or Undo prompts.
    const val TEST_NOTIFICATION_ID = -3

    const val UNDO_WINDOW_MILLIS = 60_000L

    // A short double buzz; the ~5 s tone itself is the `reminders_alarm` channel sound.
    private val TEST_VIBRATION_PATTERN = longArrayOf(0L, 400L, 200L, 400L)

    // The single Undo prompt is shared across occurrences, so the owner id is persisted: the
    // timeout alarm can then cancel the prompt only when it still belongs to its occurrence.
    private const val UNDO_PREFS = "reminder_undo"
    private const val KEY_UNDO_OWNER = "owner_occurrence_id"

    // Notification IDs are positive 31-bit ints derived from the occurrence row id.
    private const val NOTIFICATION_ID_MASK = 0x7FFFFFFFL

    // PendingIntent request codes pack a 24-bit occurrence id and a 3-bit slot, so
    // distinct occurrences and distinct actions never collide in the same component.
    private const val REQUEST_CODE_ID_MASK = 0x00FFFFFFL
    private const val REQUEST_CODE_SLOT_BITS = 3
    private const val REQUEST_CODE_SLOT_MASK = 0x7

    // Slots inside the packed request code; content and each action get their own.
    private const val ACTION_SLOT_TAKEN = 0
    private const val ACTION_SLOT_SKIP = 1
    private const val ACTION_SLOT_SNOOZE = 2
    private const val ACTION_SLOT_UNDO = 3
    private const val FULL_SCREEN_SLOT = 6
    private const val CONTENT_SLOT = 7
    private const val REVIEW_REQUEST_CODE = 8
    private const val TEST_REQUEST_CODE = 9

    private fun timeFormatter(): DateTimeFormatter =
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault())

    fun notificationIdFor(occurrenceId: Long): Int = (occurrenceId and NOTIFICATION_ID_MASK).toInt()

    fun showReminder(context: Context, task: TaskEntity, occurrence: OccurrenceEntity) {
        if (!deliverable(context, NotificationChannels.REMINDER_ALARM)) return
        val body = body(context, task)
        notify(
            context,
            occurrence.id,
            buildReminder(
                context = context,
                task = task,
                occurrenceId = occurrence.id,
                body = body,
                channelId = NotificationChannels.REMINDER_ALARM,
                ongoing = false,
                priority = NotificationCompat.PRIORITY_HIGH,
                silent = false,
                fullScreen = true,
            ),
        )
    }

    /**
     * The foreground-service notification. The service owns the ringtone, so this notification is
     * posted on a silent channel; it stays persistent for the duration of the alert.
     */
    fun foregroundAlert(
        context: Context,
        task: TaskEntity,
        occurrence: OccurrenceEntity,
    ): Notification? {
        if (!deliverable(context, NotificationChannels.REMINDER_ALARM_FGS)) return null
        return buildReminder(
            context = context,
            task = task,
            occurrenceId = occurrence.id,
            body = body(context, task),
            channelId = NotificationChannels.REMINDER_ALARM_FGS,
            ongoing = true,
            priority = NotificationCompat.PRIORITY_HIGH,
            silent = false,
            fullScreen = true,
        )
    }

    /**
     * Silent, non-alerting confirmation posted on Snooze with the same deterministic id as the
     * alerting reminder, so it replaces it without pinging. The snooze alarm later replaces this
     * with the normal alerting reminder.
     */
    fun showSnoozed(
        context: Context,
        task: TaskEntity,
        occurrence: OccurrenceEntity,
        snoozedUntil: Long,
    ) {
        if (!deliverable(context, NotificationChannels.REMINDER_ALARM)) return
        val body = context.getString(
            R.string.notification_body_snoozed_until,
            formatTime(snoozedUntil),
        )
        notify(
            context,
            occurrence.id,
            buildReminder(
                context = context,
                task = task,
                occurrenceId = occurrence.id,
                body = body,
                channelId = NotificationChannels.REMINDER_ALARM,
                ongoing = false,
                priority = NotificationCompat.PRIORITY_LOW,
                silent = true,
                fullScreen = false,
            ),
        )
    }

    /**
     * Low-importance "Done - Undo" prompt posted after Taken/Skip with its own fixed id (it must
     * not share the alerting notification's id, whose foreground-service removal could clobber
     * it). The [Notifications.ACTION_UNDO] action reverts the occurrence within the window.
     */
    fun showUndo(context: Context, task: TaskEntity, occurrence: OccurrenceEntity) {
        if (!deliverable(context, NotificationChannels.REMINDER_UNDO)) return
        val content = contentIntent(context, task.id, occurrence.id)
        val notification = NotificationCompat.Builder(context, NotificationChannels.REMINDER_UNDO)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_undo_title))
            .setContentText(context.getString(R.string.notification_undo_body, task.title))
            .setContentIntent(content)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                publicVersion(
                    context,
                    content,
                    channelId = NotificationChannels.REMINDER_UNDO,
                    title = context.getString(R.string.notification_private_title),
                    body = context.getString(R.string.notification_private_body),
                ),
            )
            .addAction(
                0,
                context.getString(R.string.notification_action_undo),
                actionIntent(context, occurrence.id, ACTION_UNDO, ACTION_SLOT_UNDO),
            )
            .build()
        try {
            NotificationManagerCompat.from(context).notify(UNDO_NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            return
        }
        setUndoOwner(context, occurrence.id)
    }

    fun cancelUndo(context: Context) {
        NotificationManagerCompat.from(context).cancel(UNDO_NOTIFICATION_ID)
        setUndoOwner(context, 0L)
    }

    fun undoOwner(context: Context): Long? =
        undoPrefs(context).getLong(KEY_UNDO_OWNER, 0L).takeIf { it > 0L }

    private fun setUndoOwner(context: Context, occurrenceId: Long) {
        undoPrefs(context).edit { putLong(KEY_UNDO_OWNER, occurrenceId) }
    }

    private fun undoPrefs(context: Context) =
        context.getSharedPreferences(UNDO_PREFS, Context.MODE_PRIVATE)

    /**
     * Turns a finished foreground alert into a dismissible one without re-alerting. Used when the
     * ring ends and no future alarm exists (a one-shot To Do, or the final repeat), so an ignored
     * alert cannot stay as a permanent, non-dismissible ongoing notification.
     */
    fun makeAlertDismissible(context: Context, task: TaskEntity, occurrence: OccurrenceEntity) {
        if (!deliverable(context, NotificationChannels.REMINDER_ALARM_FGS)) return
        notify(
            context,
            occurrence.id,
            buildReminder(
                context = context,
                task = task,
                occurrenceId = occurrence.id,
                body = body(context, task),
                channelId = NotificationChannels.REMINDER_ALARM_FGS,
                ongoing = false,
                priority = NotificationCompat.PRIORITY_LOW,
                silent = true,
                fullScreen = false,
            ),
        )
    }

    private fun body(context: Context, task: TaskEntity): String =
        if (!task.notes.isNullOrBlank()) {
            task.notes
        } else {
            context.getString(R.string.notification_body_default)
        }

    private fun buildReminder(
        context: Context,
        task: TaskEntity,
        occurrenceId: Long,
        body: String,
        channelId: String,
        ongoing: Boolean,
        priority: Int,
        silent: Boolean,
        fullScreen: Boolean,
    ): Notification {
        val content = contentIntent(context, task.id, occurrenceId)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(task.title)
            .setContentText(body)
            .setContentIntent(content)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(false)
            .setOngoing(ongoing)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(context, content, channelId = channelId))
            .addAction(
                0,
                context.getString(R.string.notification_action_taken),
                actionIntent(context, occurrenceId, ACTION_TAKEN, ACTION_SLOT_TAKEN),
            )
            // Skip routes through the alert screen so it always requires an explicit confirmation.
            .addAction(
                0,
                context.getString(R.string.notification_action_skip),
                skipConfirmIntent(context, task, occurrenceId),
            )
            .addAction(
                0,
                context.getString(R.string.notification_action_snooze),
                actionIntent(context, occurrenceId, ACTION_SNOOZE, ACTION_SLOT_SNOOZE),
            )
        if (silent) {
            builder.setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true)
                .setOnlyAlertOnce(true)
        } else {
            // Deliberately not setOnlyAlertOnce: repeated nags must re-alert until the
            // occurrence is acknowledged.
            builder.setPriority(priority)
        }
        if (fullScreen) {
            fullScreenIntent(context, task, occurrenceId)?.let {
                builder.setFullScreenIntent(it, true)
            }
        }
        return builder.build()
    }

    private fun deliverable(context: Context, channelId: String): Boolean {
        val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!permissionGranted) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        NotificationChannels.ensure(context)
        return NotificationChannels.isEnabled(context, channelId)
    }

    private fun notify(context: Context, occurrenceId: Long, notification: Notification) {
        try {
            NotificationManagerCompat.from(context).notify(
                notificationIdFor(occurrenceId),
                notification,
            )
        } catch (e: SecurityException) {
            return
        }
    }

    private fun fullScreenIntent(
        context: Context,
        task: TaskEntity,
        occurrenceId: Long,
    ): PendingIntent? {
        if (!Permissions.canUseFullScreenIntent(context)) return null
        val intent = Intent(context, ReminderAlertActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OCCURRENCE_ID, occurrenceId)
            .putExtra(EXTRA_TASK_ID, task.id)
            .putExtra(EXTRA_TASK_TITLE, task.title)
        return PendingIntent.getActivity(
            context,
            requestCode(occurrenceId, FULL_SCREEN_SLOT),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun skipConfirmIntent(
        context: Context,
        task: TaskEntity,
        occurrenceId: Long,
    ): PendingIntent {
        val intent = Intent(context, ReminderAlertActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_OCCURRENCE_ID, occurrenceId)
            .putExtra(EXTRA_TASK_ID, task.id)
            .putExtra(EXTRA_TASK_TITLE, task.title)
            .putExtra(EXTRA_CONFIRM_SKIP, true)
        return PendingIntent.getActivity(
            context,
            requestCode(occurrenceId, ACTION_SLOT_SKIP),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * Redacted lock-screen placeholder shown when the device is locked and the
     * notification is private: no task title, notes or dose text leak.
     */
    private fun publicVersion(
        context: Context,
        contentIntent: PendingIntent,
        channelId: String = NotificationChannels.REMINDER_ALARM,
        title: String = context.getString(R.string.notification_private_title),
        body: String = context.getString(R.string.notification_private_body),
    ): Notification =
        NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(contentIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()

    fun cancel(context: Context, occurrenceId: Long) {
        NotificationManagerCompat.from(context).cancel(notificationIdFor(occurrenceId))
    }

    /**
     * Posts a clearly-labelled test alert on the real reminder channel: it uses the same ~5 s
     * alarm tone and vibration, never touches Room, uses a fixed notification id, and cannot
     * collide with the Undo or daily-review prompts. Returns false when notifications are blocked.
     */
    fun showTestAlert(context: Context): Boolean {
        if (!deliverable(context, NotificationChannels.REMINDER_ALARM)) return false
        val notification = NotificationCompat.Builder(context, NotificationChannels.REMINDER_ALARM)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_test_title))
            .setContentText(context.getString(R.string.notification_test_body))
            .setContentIntent(testContentIntent(context))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setVibrate(TEST_VIBRATION_PATTERN)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(TEST_NOTIFICATION_ID, notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    private fun testContentIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context,
            TEST_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun showDailyReview(
        context: Context,
        done: Int,
        pending: Int,
        openTodo: Int,
        overdue: Int,
        highlights: List<String>,
    ): Boolean {
        val permissionGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!permissionGranted) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        NotificationChannels.ensure(context)
        if (!NotificationChannels.isEnabled(context, NotificationChannels.DAILY_REVIEW)) return false
        val summary = context.getString(R.string.daily_review_body, done, pending, openTodo)
        val overdueText = if (overdue > 0) {
            context.resources.getQuantityString(R.plurals.daily_review_overdue, overdue, overdue)
        } else {
            null
        }
        val listText = if (highlights.isEmpty()) {
            null
        } else {
            val base = context.getString(
                R.string.daily_review_pending_items,
                highlights.joinToString(", "),
            )
            val remaining = (pending + openTodo) - highlights.size
            if (remaining > 0) {
                val more = context.resources.getQuantityString(
                    R.plurals.daily_review_more,
                    remaining,
                    remaining,
                )
                "$base $more"
            } else {
                base
            }
        }
        val prompt = context.getString(R.string.daily_review_prompt)
        val bigText = listOfNotNull(overdueText, prompt, listText, summary).joinToString("\n")
        val contentText = overdueText?.let { "$it · $summary" } ?: summary
        val notification = NotificationCompat.Builder(context, NotificationChannels.DAILY_REVIEW)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.daily_review_title))
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setContentIntent(reviewContentIntent(context))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                publicVersion(
                    context,
                    reviewContentIntent(context),
                    channelId = NotificationChannels.DAILY_REVIEW,
                    title = context.getString(R.string.daily_review_private_title),
                    body = context.getString(R.string.daily_review_private_body),
                ),
            )
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(DAILY_REVIEW_ID, notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    private fun reviewContentIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_EXPAND_CHECK_IN, true)
        return PendingIntent.getActivity(
            context,
            REVIEW_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun contentIntent(context: Context, taskId: Long, occurrenceId: Long): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_EDIT_TASK_ID, taskId)
        return PendingIntent.getActivity(
            context,
            requestCode(occurrenceId, CONTENT_SLOT),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun actionIntent(
        context: Context,
        occurrenceId: Long,
        action: String,
        actionSlot: Int,
    ): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_OCCURRENCE_ID, occurrenceId)
        return PendingIntent.getBroadcast(
            context,
            requestCode(occurrenceId, actionSlot),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun requestCode(occurrenceId: Long, slot: Int): Int =
        ((occurrenceId and REQUEST_CODE_ID_MASK).toInt() shl REQUEST_CODE_SLOT_BITS) or
            (slot and REQUEST_CODE_SLOT_MASK)

    private fun formatTime(millis: Long): String =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFormatter())
}
