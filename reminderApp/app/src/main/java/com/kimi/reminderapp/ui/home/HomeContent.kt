package com.kimi.reminderapp.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.kimi.reminderapp.R
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.domain.TodoChip
import com.kimi.reminderapp.onboarding.OnboardingPrompt
import com.kimi.reminderapp.onboarding.OnboardingState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeContent(
    dailyItems: List<DailyItemUi>,
    todoItems: List<TodoItemUi>,
    doneCount: Int,
    pendingCount: Int,
    onToggleDaily: (DailyItemUi) -> Unit,
    onToggleTodo: (TodoItemUi) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onboarding: OnboardingState = OnboardingState(),
    nextDose: NextDose? = null,
    missedDoses: List<MissedDoseUi> = emptyList(),
    missedExpanded: Boolean = false,
    checkInExpanded: Boolean = true,
    onToggleCheckIn: () -> Unit = {},
    onToggleMissed: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onIssueAction: (OnboardingPrompt) -> Unit = {},
    onTestAlert: () -> Unit = {},
    onRemindLater: () -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    TextButton(onClick = onSettings) {
                        Text(stringResource(R.string.action_settings))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd) {
                Icon(
                    painter = painterResource(R.drawable.ic_add),
                    contentDescription = stringResource(R.string.action_add),
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 16.dp,
                end = 16.dp,
                bottom = 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!onboarding.isEmpty) {
                item {
                    PermissionOnboardingCard(
                        state = onboarding,
                        onIssueAction = onIssueAction,
                        onTestAlert = onTestAlert,
                        onRemindLater = onRemindLater,
                    )
                }
            }

            item {
                TodayCheckInCard(
                    doneCount = doneCount,
                    pendingCount = pendingCount,
                    items = dailyItems,
                    expanded = checkInExpanded,
                    onToggle = onToggleCheckIn,
                )
            }

            if (nextDose != null) {
                item {
                    NextDoseLine(nextDose = nextDose, pendingCount = pendingCount)
                }
            }

            if (missedDoses.isNotEmpty()) {
                item {
                    MissedDoseChip(
                        count = missedDoses.size,
                        expanded = missedExpanded,
                        onToggle = onToggleMissed,
                    )
                }
                if (missedExpanded) {
                    item {
                        SectionHeader(stringResource(R.string.home_missed_section))
                    }
                    items(missedDoses, key = { it.occurrenceId }) { dose ->
                        MissedDoseRow(dose)
                    }
                    item {
                        Text(
                            text = stringResource(R.string.home_missed_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.section_today)) }
            if (dailyItems.isEmpty()) {
                item {
                    EmptyState(
                        title = stringResource(R.string.daily_empty),
                        body = stringResource(R.string.daily_empty_body),
                    )
                }
            } else {
                items(dailyItems, key = { it.taskId }) { item ->
                    DailyChecklistRow(
                        item = item,
                        onToggle = { onToggleDaily(item) },
                        onEdit = { onEdit(item.taskId) },
                    )
                }
            }

            item { SectionHeader(stringResource(R.string.section_todo)) }
            if (todoItems.isEmpty()) {
                item {
                    EmptyState(
                        title = stringResource(R.string.todo_empty),
                        body = stringResource(R.string.todo_empty_body),
                    )
                }
            } else {
                items(todoItems, key = { it.taskId }) { item ->
                    TodoRow(
                        item = item,
                        onToggle = { onToggleTodo(item) },
                        onEdit = { onEdit(item.taskId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TodayCheckInCard(
    doneCount: Int,
    pendingCount: Int,
    items: List<DailyItemUi>,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val total = doneCount + pendingCount
    val title: String
    val body: String
    when {
        total == 0 -> {
            title = stringResource(R.string.today_none_title)
            body = stringResource(R.string.today_none_body)
        }

        pendingCount == 0 -> {
            title = stringResource(R.string.today_all_done_title)
            body = stringResource(R.string.today_all_done_body, doneCount, total)
        }

        else -> {
            title = pluralStringResource(R.plurals.today_pending_title, pendingCount, pendingCount)
            body = stringResource(R.string.today_pending_body, doneCount, total)
        }
    }
    val toggleLabel = stringResource(
        if (expanded) R.string.today_check_in_collapse else R.string.today_check_in_expand,
    )
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = toggleLabel, onClick = onToggle),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.today_card_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                Text(
                    text = toggleLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(text = title, style = MaterialTheme.typography.headlineSmall)
            if (expanded) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (total > 0) {
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(
                        progress = { doneCount.toFloat() / total },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape),
                    )
                    Spacer(Modifier.height(8.dp))
                    val progressText = stringResource(
                        R.string.today_card_progress,
                        doneCount,
                        pendingCount,
                    )
                    Text(
                        text = progressText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { stateDescription = progressText },
                    )
                }
                if (items.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    items.forEach { item ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (item.status == OccurrenceStatus.TAKEN) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f),
                            )
                            val label = when (item.status) {
                                OccurrenceStatus.TAKEN -> stringResource(R.string.status_taken)
                                OccurrenceStatus.SKIPPED -> stringResource(R.string.status_skipped)
                                OccurrenceStatus.EXPIRED -> stringResource(R.string.status_overdue)
                                OccurrenceStatus.PENDING -> if (item.overdue) {
                                    stringResource(R.string.status_overdue)
                                } else {
                                    stringResource(R.string.status_up_next)
                                }
                            }
                            Text(
                                text = item.timeLabel?.let { "$it · $label" } ?: label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(top = 8.dp)
            .semantics { heading() },
    )
}

@Composable
private fun NextDoseLine(nextDose: NextDose, pendingCount: Int) {
    val nextText = stringResource(R.string.home_next_dose, nextDose.title, nextDose.timeLabel)
    val remaining = pluralStringResource(R.plurals.today_pending_title, pendingCount, pendingCount)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = nextText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = remaining,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MissedDoseChip(count: Int, expanded: Boolean, onToggle: () -> Unit) {
    val label = pluralStringResource(R.plurals.home_missed_chip, count, count)
    val state = stringResource(
        if (expanded) R.string.home_missed_expanded else R.string.home_missed_collapsed,
    )
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Box(
            modifier = Modifier
                .clickable(onClickLabel = label, onClick = onToggle)
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp)
                .semantics { stateDescription = state },
            contentAlignment = Alignment.Center,
        ) {
            Text(text = label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun MissedDoseRow(dose: MissedDoseUi) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = dose.title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(
                text = dose.dateLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DailyChecklistRow(item: DailyItemUi, onToggle: () -> Unit, onEdit: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val isDone = item.status == OccurrenceStatus.TAKEN
    val isSkipped = item.status == OccurrenceStatus.SKIPPED
    val enabled = item.status == OccurrenceStatus.PENDING && item.occurrenceId != null
    val editLabel = stringResource(R.string.action_edit)
    val checkLabel = when {
        isDone -> stringResource(R.string.content_desc_taken, item.title)
        isSkipped -> stringResource(R.string.content_desc_skipped, item.title)
        else -> stringResource(R.string.content_desc_mark_taken, item.title)
    }

    val statusText = when {
        isDone -> stringResource(R.string.status_taken)
        isSkipped -> stringResource(R.string.status_skipped)
        item.overdue -> stringResource(R.string.status_overdue)
        item.upcoming -> stringResource(R.string.status_up_next)
        else -> stringResource(R.string.status_now)
    }
    val statusContainer = when {
        item.overdue -> scheme.errorContainer
        isDone -> scheme.primaryContainer
        else -> scheme.secondaryContainer
    }
    val statusContent = when {
        item.overdue -> scheme.onErrorContainer
        isDone -> scheme.onPrimaryContainer
        else -> scheme.onSecondaryContainer
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClickLabel = editLabel, onClick = onEdit)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                textDecoration = if (isDone) TextDecoration.LineThrough else null,
                color = if (isDone) scheme.onSurfaceVariant else scheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                item.timeLabel?.let { time ->
                    Text(
                        text = time,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                StatusPill(text = statusText, container = statusContainer, content = statusContent)
            }
            item.progress?.let { progress ->
                Spacer(Modifier.height(10.dp))
                WindowBar(progress = progress, withinWindow = item.withinWindow)
            }
        }
        Spacer(Modifier.width(12.dp))
        CheckIndicator(
            checked = isDone,
            skipped = isSkipped,
            contentDescription = checkLabel,
            modifier = Modifier.toggleable(
                value = isDone,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = { checked -> if (checked) onToggle() },
            ),
        )
    }
}

@Composable
private fun TodoRow(item: TodoItemUi, onToggle: () -> Unit, onEdit: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val editLabel = stringResource(R.string.action_edit)
    val checkLabel = if (item.done) {
        stringResource(R.string.content_desc_done, item.title)
    } else {
        stringResource(R.string.content_desc_mark_done, item.title)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClickLabel = editLabel, onClick = onEdit)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                textDecoration = if (item.done) TextDecoration.LineThrough else null,
                color = if (item.done) scheme.onSurfaceVariant else scheme.onSurface,
            )
            item.chip?.let { chip ->
                Spacer(Modifier.height(6.dp))
                StatusPill(
                    text = todoChipLabel(chip),
                    container = when (chip) {
                        TodoChip.DUE_OVERDUE -> scheme.errorContainer
                        TodoChip.DUE_TODAY, TodoChip.DUE_TOMORROW -> scheme.secondaryContainer
                        else -> scheme.surfaceVariant
                    },
                    content = when (chip) {
                        TodoChip.DUE_OVERDUE -> scheme.onErrorContainer
                        TodoChip.DUE_TODAY, TodoChip.DUE_TOMORROW -> scheme.onSecondaryContainer
                        else -> scheme.onSurfaceVariant
                    },
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        CheckIndicator(
            checked = item.done,
            skipped = false,
            contentDescription = checkLabel,
            modifier = Modifier.toggleable(
                value = item.done,
                enabled = !item.done,
                role = Role.Checkbox,
                onValueChange = { checked -> if (checked) onToggle() },
            ),
        )
    }
}

@Composable
private fun todoChipLabel(chip: TodoChip): String = stringResource(
    when (chip) {
        TodoChip.DUE_OVERDUE -> R.string.todo_chip_due_overdue
        TodoChip.DUE_TODAY -> R.string.todo_chip_due_today
        TodoChip.DUE_TOMORROW -> R.string.todo_chip_due_tomorrow
        TodoChip.DUE_LATER -> R.string.todo_chip_due_later
        TodoChip.AIM_THIS_WEEK -> R.string.todo_chip_aim_this_week
        TodoChip.AIM_LATER -> R.string.todo_chip_aim_later
    },
)

@Composable
private fun WindowBar(progress: Float, withinWindow: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val description = stringResource(
        R.string.content_desc_dose_window,
        (progress * 100).roundToInt(),
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(CircleShape)
            .background(scheme.surfaceVariant)
            .semantics { contentDescription = description },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(progress)
                .fillMaxHeight()
                .background(if (withinWindow) scheme.primary else scheme.error, CircleShape),
        )
    }
}

@Composable
private fun StatusPill(text: String, container: Color, content: Color) {
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun CheckIndicator(
    checked: Boolean,
    skipped: Boolean,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(48.dp)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .then(
                    when {
                        checked -> Modifier.background(scheme.primary)
                        skipped -> Modifier.background(scheme.surfaceVariant)
                        else -> Modifier.border(2.dp, scheme.outline, CircleShape)
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                checked -> Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = scheme.onPrimary,
                )

                skipped -> Box(
                    modifier = Modifier
                        .size(width = 12.dp, height = 2.dp)
                        .background(scheme.onSurfaceVariant, CircleShape),
                )

                else -> Unit
            }
        }
    }
}

@Composable
private fun EmptyState(title: String, body: String) {
    Column(modifier = Modifier.padding(vertical = 12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
