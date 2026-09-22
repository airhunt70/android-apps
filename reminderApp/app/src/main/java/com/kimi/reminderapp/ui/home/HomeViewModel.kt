package com.kimi.reminderapp.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kimi.reminderapp.data.OnboardingStore
import com.kimi.reminderapp.data.ReminderRepository
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.data.local.MissedDoseRow
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.data.local.TaskEntity
import com.kimi.reminderapp.data.local.TodoCompletionRow
import com.kimi.reminderapp.domain.DayBoundary
import com.kimi.reminderapp.notifications.Notifications
import com.kimi.reminderapp.onboarding.OnboardingPrompt
import com.kimi.reminderapp.onboarding.PermissionOnboarding
import com.kimi.reminderapp.onboarding.SnoozeState
import com.kimi.reminderapp.scheduling.CompletionCoordinator
import com.kimi.reminderapp.scheduling.ReminderScheduler
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.get(application)

    private val repository = ReminderRepository(db)

    private val completionCoordinator = CompletionCoordinator(application, repository)

    private val onboardingStore = OnboardingStore(application)

    private val today = MutableStateFlow(DayBoundary.today(ZoneId.systemDefault()))

    val dailyTasks: StateFlow<List<TaskEntity>> = repository.observeDailyTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val todoTasks: StateFlow<List<TaskEntity>> = repository.observeTodoTasks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val todayOccurrences: StateFlow<List<OccurrenceEntity>> = today
        .flatMapLatest { repository.observeOccurrences(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val todoCompletion: StateFlow<List<TodoCompletionRow>> = repository.observeTodoCompletion()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val missedDoses: StateFlow<List<MissedDoseRow>> = today
        .flatMapLatest { repository.observeMissedDoses(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val onboardingSnooze: StateFlow<SnoozeState> = onboardingStore.snoozeState()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SnoozeState())

    private val _undoPrompt = MutableStateFlow<Long?>(null)
    val undoPrompt: StateFlow<Long?> = _undoPrompt.asStateFlow()

    private val _undoExpired = MutableStateFlow(0L)
    val undoExpired: StateFlow<Long> = _undoExpired.asStateFlow()

    private var undoTimeoutJob: Job? = null

    fun onResume() {
        today.value = DayBoundary.today(ZoneId.systemDefault())
        viewModelScope.launch {
            ReminderScheduler.ensureNextAndRearm(getApplication())
        }
    }

    fun snoozeOnboarding(prompts: Set<OnboardingPrompt>) {
        if (prompts.isEmpty()) return
        val until = System.currentTimeMillis() + PermissionOnboarding.SNOOZE_DURATION_MILLIS
        viewModelScope.launch {
            onboardingStore.snooze(prompts.map { it.name }.toSet(), until)
        }
    }

    fun complete(occurrenceId: Long) {
        viewModelScope.launch {
            completionCoordinator.completeOccurrence(occurrenceId, OccurrenceStatus.TAKEN)
            showUndoPrompt(occurrenceId)
        }
    }

    fun completeTodo(taskId: Long) {
        viewModelScope.launch {
            val occurrenceId = completionCoordinator.completeOpenOccurrence(
                taskId,
                OccurrenceStatus.TAKEN,
            )
            if (occurrenceId != null) showUndoPrompt(occurrenceId)
        }
    }

    fun undo() {
        val occurrenceId = _undoPrompt.value ?: return
        clearUndoPrompt()
        viewModelScope.launch {
            if (!completionCoordinator.undoOccurrence(occurrenceId)) {
                _undoExpired.value += 1
            }
        }
    }

    fun dismissUndo() {
        clearUndoPrompt()
    }

    /**
     * The in-app prompt mirrors the notification's ~60 s window: kept up until the user acts or the
     * window expires, never a fixed-duration Snackbar that outlives (or under-lives) the backend.
     */
    private fun showUndoPrompt(occurrenceId: Long) {
        clearUndoPrompt()
        _undoPrompt.value = occurrenceId
        undoTimeoutJob = viewModelScope.launch {
            delay(Notifications.UNDO_WINDOW_MILLIS)
            if (_undoPrompt.value == occurrenceId) _undoPrompt.value = null
        }
    }

    private fun clearUndoPrompt() {
        undoTimeoutJob?.cancel()
        undoTimeoutJob = null
        _undoPrompt.value = null
    }
}
