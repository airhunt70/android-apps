package com.kimi.reminderapp.ui.edit

import android.app.Application
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kimi.reminderapp.data.ReminderRepository
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.ListKind
import com.kimi.reminderapp.data.local.NagPolicy
import com.kimi.reminderapp.data.local.ScheduleType
import com.kimi.reminderapp.data.local.TaskEntity
import com.kimi.reminderapp.domain.RepeatIntervals
import com.kimi.reminderapp.domain.ReminderSchedule
import com.kimi.reminderapp.domain.TaskDraftRules
import com.kimi.reminderapp.notifications.Notifications
import com.kimi.reminderapp.scheduling.AlarmScheduler
import com.kimi.reminderapp.scheduling.CompletionCoordinator
import com.kimi.reminderapp.scheduling.ReminderScheduler
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.launch

enum class EditorError {
    TITLE_REQUIRED,
    INVALID_INTERVAL,
    INVALID_MAX_REPEATS,
    NOT_FOUND,
    SAVE_FAILED,
    LOAD_FAILED,
}

data class EditorState(
    val loaded: Boolean = false,
    val taskId: Long? = null,
    val title: String = "",
    val notes: String = "",
    val listKind: ListKind = ListKind.DAILY,
    val time: LocalTime = LocalTime.of(8, 0),
    val repeatIntervalMinutes: Int = RepeatIntervals.DEFAULT_MINUTES,
    val useCustomInterval: Boolean = false,
    val customInterval: String = "",
    val quietHoursStart: LocalTime = LocalTime.of(22, 0),
    val quietHoursEnd: LocalTime = LocalTime.of(7, 0),
    val maxRepeats: String = "",
    val hasStopTime: Boolean = false,
    val stopTime: LocalTime = LocalTime.of(21, 0),
    val dueAt: LocalDateTime? = null,
    val softDueAt: LocalDateTime? = null,
    val error: EditorError? = null,
    val saving: Boolean = false,
    /**
     * One-shot completion signal. Incremented exactly once per successful save/delete; the screen
     * observes it and closes. It is 0 on a fresh load, so reopening the editor never auto-closes.
     */
    val completionToken: Long = 0,
)

class TaskEditorViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.get(application)
    private val repository = ReminderRepository(db)
    private val completionCoordinator = CompletionCoordinator(application, repository)

    var state by mutableStateOf(EditorState())
        private set

    private var session = EditorSession()
    private var originalTask: TaskEntity? = null
    private var saving = false

    fun load(taskId: Long?) {
        if (!session.shouldLoad(taskId)) return
        session = session.loaded(taskId)
        // Keep the completion token monotonic across reloads; the screen only reacts to tokens
        // produced after it mounted, so a stale token can never auto-close a reopened editor.
        val token = state.completionToken
        if (taskId == null) {
            originalTask = null
            state = EditorState(loaded = true, taskId = null, completionToken = token)
            return
        }
        originalTask = null
        state = EditorState(loaded = false, completionToken = token)
        val requested = taskId
        viewModelScope.launch {
            try {
                val task = repository.getTask(requested)
                if (session.loadedTaskId != requested) return@launch
                val completionToken = maxOf(token, state.completionToken)
                originalTask = task
                state = if (task == null) {
                    EditorState(
                        loaded = true,
                        error = EditorError.NOT_FOUND,
                        completionToken = completionToken,
                    )
                } else {
                    task.toEditorState(ZoneId.systemDefault()).copy(completionToken = completionToken)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Loading task $requested failed", e)
                state = EditorState(
                    loaded = true,
                    error = EditorError.LOAD_FAILED,
                    completionToken = maxOf(token, state.completionToken),
                )
            }
        }
    }

    fun update(transform: (EditorState) -> EditorState) {
        state = transform(state).copy(error = null)
    }

    /**
     * Explicit Back/Cancel: forget the current visit so the next load reloads from the database
     * and the unsaved draft is discarded. The completion token stays monotonic so an already
     * delivered save/delete signal can never re-close a later visit.
     */
    fun discardDraft() {
        session = session.discarded()
    }

    fun save() {
        if (saving || session.completionPending) return
        val current = state
        if (!TaskDraftRules.isValidTitle(current.title)) {
            state = current.copy(error = EditorError.TITLE_REQUIRED)
            return
        }
        if (current.listKind == ListKind.DAILY) {
            if (current.useCustomInterval && !RepeatIntervals.isValidInterval(current.customInterval)) {
                state = current.copy(error = EditorError.INVALID_INTERVAL)
                return
            }
            if (!TaskDraftRules.isValidMaxRepeats(current.maxRepeats)) {
                state = current.copy(error = EditorError.INVALID_MAX_REPEATS)
                return
            }
        }
        saving = true
        state = current.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val zone = ZoneId.systemDefault()
                val today = LocalDate.now(zone)
                if (current.listKind == ListKind.DAILY) {
                    saveDaily(current, today, now, zone)
                } else {
                    saveTodo(current, now, zone)
                }
                complete()
            } catch (e: Exception) {
                Log.e(TAG, "Saving task failed", e)
                state = state.copy(saving = false, error = EditorError.SAVE_FAILED)
            } finally {
                saving = false
            }
        }
    }

    fun delete() {
        if (saving || session.completionPending) return
        val task = originalTask
        if (task == null) {
            complete()
            return
        }
        saving = true
        state = state.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                completionCoordinator.expireTask(task.id)
                complete()
            } catch (e: Exception) {
                Log.e(TAG, "Deleting task ${task.id} failed", e)
                state = state.copy(saving = false, error = EditorError.SAVE_FAILED)
            } finally {
                saving = false
            }
        }
    }

    private fun complete() {
        session = session.completed()
        state = state.copy(saving = false, completionToken = state.completionToken + 1)
    }

    private suspend fun saveDaily(
        current: EditorState,
        today: LocalDate,
        now: Long,
        zone: ZoneId,
    ) {
        val application = getApplication<Application>()
        val interval = if (current.useCustomInterval) {
            RepeatIntervals.parseIntervalOrNull(current.customInterval)
                ?: RepeatIntervals.DEFAULT_MINUTES
        } else {
            current.repeatIntervalMinutes
        }
        val existing = originalTask
        val time = current.time
        val task = TaskEntity(
            id = existing?.id ?: 0,
            title = current.title.trim(),
            notes = TaskDraftRules.normalizedNotes(current.notes),
            listKind = ListKind.DAILY,
            scheduleType = ScheduleType.RECURRING,
            recurrence = existing?.recurrence ?: "daily",
            dueAt = null,
            softDueAt = null,
            scheduledTime = time,
            nagPolicy = NagPolicy.REPEAT_UNTIL_DONE,
            repeatIntervalMinutes = interval,
            quietHoursStart = current.quietHoursStart,
            quietHoursEnd = current.quietHoursEnd,
            repeatStopTime = if (current.hasStopTime) current.stopTime else null,
            maxRepeats = TaskDraftRules.parseMaxRepeats(current.maxRepeats),
            createdAt = existing?.createdAt ?: now,
            archived = false,
        )
        val scheduledAt = today.atTime(time).atZone(zone).toInstant().toEpochMilli()
        val outcome = repository.saveDaily(task, today, scheduledAt, now)
        cancelExpired(application, outcome.expiredOccurrenceIds)
        outcome.occurrence?.let { occurrence ->
            AlarmScheduler(application).schedule(occurrence, outcome.task, now, zone)
        }
        ReminderScheduler.ensureNextAndRearm(application)
    }

    private suspend fun saveTodo(current: EditorState, now: Long, zone: ZoneId) {
        val application = getApplication<Application>()
        val existing = originalTask
        val dueAt = current.dueAt?.atZone(zone)?.toInstant()?.toEpochMilli()
        val softDueAt = current.softDueAt?.atZone(zone)?.toInstant()?.toEpochMilli()
        val task = TaskEntity(
            id = existing?.id ?: 0,
            title = current.title.trim(),
            notes = TaskDraftRules.normalizedNotes(current.notes),
            listKind = ListKind.TODO,
            scheduleType = ScheduleType.ONE_SHOT,
            recurrence = null,
            dueAt = dueAt,
            softDueAt = softDueAt,
            scheduledTime = null,
            nagPolicy = if (dueAt != null) NagPolicy.ON_DUE else NagPolicy.NONE,
            repeatIntervalMinutes = current.repeatIntervalMinutes,
            quietHoursStart = current.quietHoursStart,
            quietHoursEnd = current.quietHoursEnd,
            repeatStopTime = null,
            maxRepeats = null,
            createdAt = existing?.createdAt ?: now,
            archived = false,
        )
        val outcome = repository.saveTodo(task, now)
        cancelExpired(application, outcome.expiredOccurrenceIds)
        val occurrence = outcome.occurrence
        when {
            occurrence == null -> Unit
            dueAt != null -> AlarmScheduler(application).schedule(occurrence, outcome.task, now, zone)
            else -> {
                AlarmScheduler(application).cancel(occurrence.id)
                Notifications.cancel(application, occurrence.id)
            }
        }
    }

    private fun cancelExpired(application: Application, occurrenceIds: List<Long>) {
        if (occurrenceIds.isEmpty()) return
        val scheduler = AlarmScheduler(application)
        occurrenceIds.forEach { id ->
            scheduler.cancel(id)
            Notifications.cancel(application, id)
        }
    }

    private companion object {
        const val TAG = "TaskEditor"
    }
}

private fun TaskEntity.toEditorState(zone: ZoneId): EditorState {
    val timeOfDay = scheduledTime
        ?: dueAt?.let { ReminderSchedule.localTimeOf(it, zone) }
        ?: ReminderSchedule.localTimeOf(createdAt, zone)
    return when (listKind) {
        ListKind.DAILY -> EditorState(
            loaded = true,
            taskId = id,
            title = title,
            notes = notes.orEmpty(),
            listKind = ListKind.DAILY,
            time = timeOfDay,
            repeatIntervalMinutes = repeatIntervalMinutes,
            useCustomInterval = !RepeatIntervals.isPreset(repeatIntervalMinutes),
            customInterval = if (RepeatIntervals.isPreset(repeatIntervalMinutes)) {
                ""
            } else {
                repeatIntervalMinutes.toString()
            },
            quietHoursStart = quietHoursStart,
            quietHoursEnd = quietHoursEnd,
            maxRepeats = maxRepeats?.toString().orEmpty(),
            hasStopTime = repeatStopTime != null,
            stopTime = repeatStopTime ?: LocalTime.of(21, 0),
        )

        ListKind.TODO -> EditorState(
            loaded = true,
            taskId = id,
            title = title,
            notes = notes.orEmpty(),
            listKind = ListKind.TODO,
            dueAt = dueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() },
            softDueAt = softDueAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() },
        )
    }
}
