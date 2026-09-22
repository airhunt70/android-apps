@file:Suppress("ObsoleteSdkInt")

package com.kimi.reminderapp.notifications

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.app.NotificationCompat
import com.kimi.reminderapp.R
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.OccurrenceDao
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.data.local.TaskEntity
import com.kimi.reminderapp.domain.ReminderSchedule
import com.kimi.reminderapp.scheduling.AlarmScheduler
import com.kimi.reminderapp.scheduling.Permissions
import java.time.ZoneId
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Plays the bounded alarm for a PENDING reminder and holds a persistent foreground notification so
 * the alert survives Doze and screen-off. Audio owns the ring (its notification channel is silent)
 * and stops at [RING_DURATION_MILLIS]; the notification is detached and left posted until the user
 * acts or the chain re-arms. If no future alarm exists (a one-shot To Do, or the final repeat) the
 * finished notification is made dismissible instead of staying permanently ongoing.
 */
class ReminderAlertService : Service() {
    @VisibleForTesting
    internal var lastJob: Job? = null
        private set

    @VisibleForTesting
    internal var occurrenceDaoOverride: OccurrenceDao? = null

    // Test seam: the 1-based startForeground call that should throw, to exercise the fallback.
    @VisibleForTesting
    internal var startForegroundFailure: Int? = null
    private var startForegroundCalls = 0

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error ->
            Log.e(TAG, "Alert service coroutine failed", error)
        },
    )
    private val handler = Handler(Looper.getMainLooper())
    private val stopAudioRunnable = Runnable { finishRing() }

    private var ringtone: Ringtone? = null
    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var audioStarted = false

    private var alertTask: TaskEntity? = null
    private var alertOccurrence: OccurrenceEntity? = null
    private var keepNotificationPersistent = true

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val occurrenceId = intent?.getLongExtra(Notifications.EXTRA_OCCURRENCE_ID, -1L) ?: -1L
        if (occurrenceId <= 0) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        // A service started with startForegroundService must post a notification promptly and must
        // not stop before doing so. Post a silent placeholder, then replace it once validated.
        // Channels are created at app startup; do not re-create them here, because that would
        // override a user-disabled channel before the eligibility check runs.
        val placeholderPosted = runCatching {
            startForegroundCompat(Notifications.notificationIdFor(occurrenceId), placeholder())
        }.isSuccess
        if (!placeholderPosted) {
            // A blocked/misconfigured FGS type must degrade to a notification-only alert instead
            // of crashing the process.
            lastJob = scope.launch {
                try {
                    notifyOnly(occurrenceId)
                } finally {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf(startId)
                }
            }
            return START_NOT_STICKY
        }
        lastJob = scope.launch { handle(occurrenceId, startId) }
        return START_REDELIVER_INTENT
    }

    private suspend fun handle(occurrenceId: Long, startId: Int) {
        val db = AppDatabase.get(this)
        val occurrence = (occurrenceDaoOverride ?: db.occurrenceDao()).getById(occurrenceId)
        val task = occurrence?.let { db.taskDao().getById(it.taskId) }
        if (occurrence == null || task == null ||
            occurrence.status != OccurrenceStatus.PENDING || task.archived ||
            !Permissions.notificationsGranted(this)
        ) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return
        }
        val notification = Notifications.foregroundAlert(this, task, occurrence)
        if (notification == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return
        }
        val foregroundPosted = runCatching {
            startForegroundCompat(Notifications.notificationIdFor(occurrenceId), notification)
        }.isSuccess
        if (!foregroundPosted) {
            // The FGS type is not allowed / access was revoked: stop the foreground state and
            // fall back to the notification-only alert rather than letting the exception crash.
            stopForeground(STOP_FOREGROUND_REMOVE)
            Notifications.showReminder(this, task, occurrence)
            stopSelf(startId)
            return
        }
        alertTask = task
        alertOccurrence = occurrence
        keepNotificationPersistent = hasFutureAlarm(occurrence, task)
        startAlarm()
        handler.removeCallbacks(stopAudioRunnable)
        handler.postDelayed(stopAudioRunnable, RING_DURATION_MILLIS)
    }

    /**
     * Whether the occurrence is re-armed after this ring. A one-shot To Do (or a repeat at its cap
     * or past its cutoff) has no future alarm, so its finished alert must become dismissible rather
     * than a permanent ongoing notification.
     */
    private fun hasFutureAlarm(occurrence: OccurrenceEntity, task: TaskEntity): Boolean {
        val now = System.currentTimeMillis()
        val state = AlarmScheduler.alarmState(occurrence, task)
        return ReminderSchedule.nextAlarmMillis(state, now, ZoneId.systemDefault()) != null
    }

    private suspend fun notifyOnly(occurrenceId: Long) {
        val db = AppDatabase.get(this)
        val occurrence = (occurrenceDaoOverride ?: db.occurrenceDao()).getById(occurrenceId) ?: return
        val task = db.taskDao().getById(occurrence.taskId) ?: return
        if (occurrence.status != OccurrenceStatus.PENDING || task.archived ||
            !Permissions.notificationsGranted(this)
        ) {
            return
        }
        Notifications.showReminder(this, task, occurrence)
    }

    @VisibleForTesting
    internal fun finishRing() {
        stopAlarm()
        // Detach so the notification stays visible after the service goes away, then stop. If no
        // future alarm exists, clear the ongoing flag so the user can dismiss a finished alert.
        stopForeground(STOP_FOREGROUND_DETACH)
        val task = alertTask
        val occurrence = alertOccurrence
        if (!keepNotificationPersistent && task != null && occurrence != null) {
            Notifications.makeAlertDismissible(this, task, occurrence)
        }
        stopSelf()
    }

    private fun startAlarm() {
        if (audioStarted) return
        audioStarted = true
        startVibration()
        startRingtone()
    }

    private fun startRingtone() {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val tone = uri?.let {
            runCatching { RingtoneManager.getRingtone(applicationContext, it) }.getOrNull()
        }
        if (tone != null) {
            val played = runCatching {
                tone.audioAttributes = alarmAttributes()
                tone.play()
            }.isSuccess
            if (played) {
                ringtone = tone
                return
            }
        }
        startBundledLoop()
    }

    private fun startBundledLoop() {
        runCatching {
            val player = MediaPlayer()
            player.setAudioAttributes(alarmAttributes())
            resources.openRawResourceFd(R.raw.reminder_alarm)?.use { fd ->
                player.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
            } ?: return
            player.isLooping = true
            player.prepare()
            player.start()
            mediaPlayer = player
        }
    }

    private fun startVibration() {
        val service = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        } ?: return
        if (!service.hasVibrator()) return
        runCatching {
            service.vibrate(VibrationEffect.createWaveform(VIBRATION_PATTERN, 0))
            vibrator = service
        }
    }

    private fun stopAlarm() {
        audioStarted = false
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    private fun startForegroundCompat(id: Int, notification: Notification) {
        startForegroundCalls++
        if (startForegroundFailure == startForegroundCalls) {
            throw SecurityException("Simulated foreground-service start failure")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(id, notification)
        }
    }

    private fun placeholder(): Notification =
        NotificationCompat.Builder(this, NotificationChannels.REMINDER_ALARM_FGS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notification_body_default))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()

    private fun alarmAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_DETACH)
        handler.removeCallbacks(stopAudioRunnable)
        stopAlarm()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val RING_DURATION_MILLIS = 2 * 60_000L

        const val ACTION_START = "com.kimi.reminderapp.action.START_ALERT"

        private const val TAG = "ReminderAlert"

        private val VIBRATION_PATTERN = longArrayOf(0L, 800L, 800L)

        fun startIntent(context: Context, occurrenceId: Long): Intent =
            Intent(context, ReminderAlertService::class.java)
                .setAction(ACTION_START)
                .putExtra(Notifications.EXTRA_OCCURRENCE_ID, occurrenceId)

        fun stop(context: Context) {
            context.stopService(Intent(context, ReminderAlertService::class.java))
        }
    }
}
