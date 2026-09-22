@file:Suppress("ObsoleteSdkInt")

package com.kimi.reminderapp.ui.home

import android.Manifest
import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kimi.reminderapp.R
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.domain.DayBoundary
import com.kimi.reminderapp.domain.TodoChip
import com.kimi.reminderapp.notifications.NotificationChannels
import com.kimi.reminderapp.notifications.Notifications
import com.kimi.reminderapp.onboarding.OnboardingPrompt
import com.kimi.reminderapp.onboarding.PermissionOnboarding
import com.kimi.reminderapp.scheduling.Permissions
import com.kimi.reminderapp.ui.theme.ReminderAppTheme
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onSettings: () -> Unit,
    expandCheckInRequest: Int = 0,
    viewModel: HomeViewModel = viewModel(),
) {
    val dailyTasks by viewModel.dailyTasks.collectAsStateWithLifecycle()
    val todoTasks by viewModel.todoTasks.collectAsStateWithLifecycle()
    val occurrences by viewModel.todayOccurrences.collectAsStateWithLifecycle()
    val todoCompletion by viewModel.todoCompletion.collectAsStateWithLifecycle()
    val missedDoseRows by viewModel.missedDoses.collectAsStateWithLifecycle()
    val onboardingSnooze by viewModel.onboardingSnooze.collectAsStateWithLifecycle()
    val undoPrompt by viewModel.undoPrompt.collectAsStateWithLifecycle()
    val undoExpired by viewModel.undoExpired.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var permissionSnapshot by remember { mutableStateOf(Permissions.snapshot(context)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var checkInExpanded by rememberSaveable { mutableStateOf(true) }
    var missedExpanded by rememberSaveable { mutableStateOf(false) }
    var zone by remember { mutableStateOf(ZoneId.systemDefault()) }
    val today = remember(now, zone) { DayBoundary.dateOf(now, zone) }

    LaunchedEffect(expandCheckInRequest) {
        if (expandCheckInRequest > 0) checkInExpanded = true
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        permissionSnapshot = Permissions.snapshot(context)
        now = System.currentTimeMillis()
        zone = ZoneId.systemDefault()
        viewModel.onResume()
    }
    LaunchedEffect(zone) {
        while (true) {
            val current = System.currentTimeMillis()
            val nextMidnight = DayBoundary.startOfDayMillis(
                DayBoundary.today(zone).plusDays(1),
                zone,
            )
            delay((nextMidnight - current).coerceAtLeast(1_000L))
            now = System.currentTimeMillis()
            viewModel.onResume()
        }
    }

    val onboarding = remember(permissionSnapshot, onboardingSnooze, now) {
        PermissionOnboarding.evaluate(permissionSnapshot, Build.VERSION.SDK_INT, onboardingSnooze, now)
    }
    val activity = Permissions.findActivity(context)
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionSnapshot = Permissions.snapshot(context)
        if (!granted && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        ) {
            // Permanently denied: route the onboarding CTA to system settings.
            Permissions.openNotificationSettings(context)
        }
    }

    val dailyItems = remember(dailyTasks, occurrences, now) {
        dailyTasks.toDailyItems(occurrences, now)
    }
    val todoItems = remember(todoTasks, todoCompletion, today, zone) {
        todoTasks.toTodoItems(todoCompletion, today, zone)
    }
    val dailyProgress = remember(dailyItems) { dailyItems.toDailyProgress() }
    val nextDose = remember(dailyItems) { dailyItems.nextDose() }
    val missedUi = remember(missedDoseRows, zone) { missedDoseRows.toMissedUi(zone) }
    val undoMessage = stringResource(R.string.snackbar_marked_done)
    val undoAction = stringResource(R.string.notification_action_undo)
    val undoExpiredMessage = stringResource(R.string.snackbar_undo_expired)
    val testAlertSentMessage = stringResource(R.string.snackbar_test_alert_sent)
    val testAlertBlockedMessage = stringResource(R.string.snackbar_test_alert_blocked)

    LaunchedEffect(undoPrompt) {
        if (undoPrompt == null) return@LaunchedEffect
        // Indefinite: the ViewModel clears the prompt when the ~60 s window closes (or the user
        // acts), which cancels this effect and dismisses the Snackbar.
        val result = snackbarHostState.showSnackbar(
            message = undoMessage,
            actionLabel = undoAction,
            duration = SnackbarDuration.Indefinite,
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undo()
        } else {
            viewModel.dismissUndo()
        }
    }

    LaunchedEffect(undoExpired) {
        if (undoExpired > 0) snackbarHostState.showSnackbar(undoExpiredMessage)
    }

    HomeContent(
        dailyItems = dailyItems,
        todoItems = todoItems,
        doneCount = dailyProgress.done,
        pendingCount = dailyProgress.pending,
        onToggleDaily = { item -> item.occurrenceId?.let(viewModel::complete) },
        onToggleTodo = { item -> viewModel.completeTodo(item.taskId) },
        onAdd = onAdd,
        onEdit = onEdit,
        onSettings = onSettings,
        checkInExpanded = checkInExpanded,
        onToggleCheckIn = { checkInExpanded = !checkInExpanded },
        onboarding = onboarding,
        nextDose = nextDose,
        missedDoses = missedUi,
        missedExpanded = missedExpanded,
        onToggleMissed = { missedExpanded = !missedExpanded },
        snackbarHostState = snackbarHostState,
        onIssueAction = { issue ->
            when (issue) {
                OnboardingPrompt.NOTIFICATIONS -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        Permissions.openNotificationSettings(context)
                    }
                }

                OnboardingPrompt.REMINDER_CHANNEL ->
                    Permissions.openChannelSettings(context, NotificationChannels.REMINDER_ALARM)

                OnboardingPrompt.REMINDER_CHANNEL_FGS ->
                    Permissions.openChannelSettings(context, NotificationChannels.REMINDER_ALARM_FGS)

                OnboardingPrompt.EXACT_ALARMS -> Permissions.openExactAlarmSettings(context)
                OnboardingPrompt.FULL_SCREEN_INTENT ->
                    Permissions.openFullScreenIntentSettings(context)

                OnboardingPrompt.BATTERY_OPTIMIZATION ->
                    Permissions.openBatteryOptimizationSettings(context)

                OnboardingPrompt.RINGER, OnboardingPrompt.ALARM_VOLUME ->
                    Permissions.openSoundSettings(context)
            }
        },
        onTestAlert = {
            val posted = Notifications.showTestAlert(context)
            scope.launch {
                snackbarHostState.showSnackbar(
                    if (posted) testAlertSentMessage else testAlertBlockedMessage,
                )
            }
        },
        onRemindLater = { viewModel.snoozeOnboarding(onboarding.issues.toSet()) },
    )
}

private fun previewDailyItems(): List<DailyItemUi> = listOf(
    DailyItemUi(
        taskId = 1,
        occurrenceId = 1,
        title = "Vitamin D",
        timeLabel = "08:00",
        status = OccurrenceStatus.TAKEN,
        progress = 0.17f,
        withinWindow = true,
        overdue = false,
        upcoming = false,
    ),
    DailyItemUi(
        taskId = 2,
        occurrenceId = 2,
        title = "Blood pressure med",
        timeLabel = "09:00",
        status = OccurrenceStatus.PENDING,
        progress = 1f,
        withinWindow = false,
        overdue = true,
        upcoming = false,
    ),
    DailyItemUi(
        taskId = 3,
        occurrenceId = 3,
        title = "Magnesium",
        timeLabel = "21:00",
        status = OccurrenceStatus.PENDING,
        progress = 0.4f,
        withinWindow = true,
        overdue = false,
        upcoming = true,
    ),
)

private fun previewTodoItems(): List<TodoItemUi> = listOf(
    TodoItemUi(taskId = 1, title = "Refill prescription", chip = TodoChip.DUE_TODAY),
    TodoItemUi(taskId = 2, title = "Book dentist appointment", chip = TodoChip.AIM_THIS_WEEK),
    TodoItemUi(taskId = 3, title = "Update emergency contacts", chip = null),
)

@Preview(name = "Home light", showBackground = true)
@Composable
private fun HomeContentPreview() {
    ReminderAppTheme(dynamicColor = false) {
        HomeContent(
            dailyItems = previewDailyItems(),
            todoItems = previewTodoItems(),
            doneCount = 1,
            pendingCount = 2,
            onToggleDaily = {},
            onToggleTodo = {},
            onAdd = {},
            onEdit = {},
            onSettings = {},
        )
    }
}

@Preview(name = "Home dark", uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
private fun HomeContentDarkPreview() {
    ReminderAppTheme(darkTheme = true, dynamicColor = false) {
        HomeContent(
            dailyItems = previewDailyItems(),
            todoItems = previewTodoItems(),
            doneCount = 1,
            pendingCount = 2,
            onToggleDaily = {},
            onToggleTodo = {},
            onAdd = {},
            onEdit = {},
            onSettings = {},
        )
    }
}

@Preview(name = "Home all done", showBackground = true)
@Composable
private fun HomeContentAllDonePreview() {
    ReminderAppTheme(dynamicColor = false) {
        HomeContent(
            dailyItems = previewDailyItems().map {
                it.copy(
                    status = OccurrenceStatus.TAKEN,
                    progress = 0.25f,
                    overdue = false,
                    upcoming = false,
                )
            },
            todoItems = emptyList(),
            doneCount = 3,
            pendingCount = 0,
            onToggleDaily = {},
            onToggleTodo = {},
            onAdd = {},
            onEdit = {},
            onSettings = {},
        )
    }
}

@Preview(name = "Home empty", showBackground = true)
@Composable
private fun HomeContentEmptyPreview() {
    ReminderAppTheme(dynamicColor = false) {
        HomeContent(
            dailyItems = emptyList(),
            todoItems = emptyList(),
            doneCount = 0,
            pendingCount = 0,
            onToggleDaily = {},
            onToggleTodo = {},
            onAdd = {},
            onEdit = {},
            onSettings = {},
        )
    }
}
