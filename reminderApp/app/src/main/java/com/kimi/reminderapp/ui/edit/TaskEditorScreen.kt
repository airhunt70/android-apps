package com.kimi.reminderapp.ui.edit

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kimi.reminderapp.R
import com.kimi.reminderapp.data.local.ListKind
import com.kimi.reminderapp.domain.RepeatIntervals
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskEditorScreen(
    taskId: Long?,
    onDone: () -> Unit,
    onBack: () -> Unit,
    viewModel: TaskEditorViewModel = viewModel(),
) {
    BackHandler {
        viewModel.discardDraft()
        onBack()
    }
    LaunchedEffect(taskId) { viewModel.load(taskId) }
    val state = viewModel.state
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val initialCompletionToken = remember { state.completionToken }
    LaunchedEffect(state.completionToken) {
        if (state.completionToken > initialCompletionToken) onDone()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (taskId == null) R.string.editor_title_new else R.string.editor_title_edit,
                        ),
                    )
                },
                navigationIcon = {
                    TextButton(
                        onClick = {
                            viewModel.discardDraft()
                            onBack()
                        },
                    ) {
                        Text(stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (taskId != null && state.loaded) {
                        TextButton(onClick = { showDeleteConfirm = true }) {
                            Text(stringResource(R.string.action_delete))
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        if (!state.loaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.error == EditorError.NOT_FOUND) {
                Text(
                    text = stringResource(R.string.editor_not_found),
                    color = MaterialTheme.colorScheme.error,
                )
                return@Column
            }

            val errorMessage = when (state.error) {
                EditorError.SAVE_FAILED -> stringResource(R.string.editor_save_failed)
                EditorError.LOAD_FAILED -> stringResource(R.string.editor_load_failed)
                else -> null
            }
            if (errorMessage != null) {
                Text(text = errorMessage, color = MaterialTheme.colorScheme.error)
            }

            OutlinedTextField(
                value = state.title,
                onValueChange = { value -> viewModel.update { it.copy(title = value) } },
                label = { Text(stringResource(R.string.editor_title_label)) },
                isError = state.error == EditorError.TITLE_REQUIRED,
                supportingText = if (state.error == EditorError.TITLE_REQUIRED) {
                    { Text(stringResource(R.string.editor_title_required)) }
                } else {
                    null
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = state.notes,
                onValueChange = { value -> viewModel.update { it.copy(notes = value) } },
                label = { Text(stringResource(R.string.editor_notes_label)) },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )

            KindSelector(
                selected = state.listKind,
                onSelect = { kind -> viewModel.update { it.copy(listKind = kind) } },
            )

            HorizontalDivider()

            if (state.listKind == ListKind.DAILY) {
                DailyFields(state = state, update = viewModel::update)
            } else {
                TodoFields(state = state, update = viewModel::update)
            }

            Button(
                onClick = { viewModel.save() },
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_save))
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.editor_delete_confirm_title)) },
            text = { Text(stringResource(R.string.editor_delete_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.delete()
                    },
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun KindSelector(selected: ListKind, onSelect: (ListKind) -> Unit) {
    Column {
        Text(
            text = stringResource(R.string.editor_kind_label),
            style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = selected == ListKind.DAILY,
                onClick = { onSelect(ListKind.DAILY) },
                label = { Text(stringResource(R.string.editor_kind_daily)) },
            )
            FilterChip(
                selected = selected == ListKind.TODO,
                onClick = { onSelect(ListKind.TODO) },
                label = { Text(stringResource(R.string.editor_kind_todo)) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyFields(state: EditorState, update: ((EditorState) -> EditorState) -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SectionTitle(stringResource(R.string.editor_times_label))
        AssistChip(
            onClick = {
                showTimePicker(context, state.time) { picked ->
                    update { it.copy(time = picked) }
                }
            },
            label = { Text(formatTime(state.time)) },
        )

        HorizontalDivider()
        SectionTitle(stringResource(R.string.editor_interval_label))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RepeatIntervals.PRESETS.forEach { minutes ->
                FilterChip(
                    selected = !state.useCustomInterval && state.repeatIntervalMinutes == minutes,
                    onClick = {
                        update { it.copy(repeatIntervalMinutes = minutes, useCustomInterval = false) }
                    },
                    label = { Text(stringResource(R.string.editor_interval_preset, minutes)) },
                )
            }
            FilterChip(
                selected = state.useCustomInterval,
                onClick = { update { it.copy(useCustomInterval = true) } },
                label = { Text(stringResource(R.string.editor_interval_custom)) },
            )
        }
        if (state.useCustomInterval) {
            OutlinedTextField(
                value = state.customInterval,
                onValueChange = { value -> update { it.copy(customInterval = value) } },
                label = { Text(stringResource(R.string.editor_interval_custom_hint)) },
                isError = state.error == EditorError.INVALID_INTERVAL,
                supportingText = if (state.error == EditorError.INVALID_INTERVAL) {
                    {
                        Text(
                            stringResource(
                                R.string.editor_interval_invalid,
                                RepeatIntervals.MIN_MINUTES,
                                RepeatIntervals.MAX_MINUTES,
                            ),
                        )
                    }
                } else {
                    null
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HorizontalDivider()
        SectionTitle(stringResource(R.string.editor_quiet_label))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    showTimePicker(context, state.quietHoursStart) { picked ->
                        update { it.copy(quietHoursStart = picked) }
                    }
                },
            ) {
                Text(
                    stringResource(
                        R.string.editor_quiet_range,
                        stringResource(R.string.editor_quiet_start),
                        formatTime(state.quietHoursStart),
                    ),
                )
            }
            OutlinedButton(
                onClick = {
                    showTimePicker(context, state.quietHoursEnd) { picked ->
                        update { it.copy(quietHoursEnd = picked) }
                    }
                },
            ) {
                Text(
                    stringResource(
                        R.string.editor_quiet_range,
                        stringResource(R.string.editor_quiet_end),
                        formatTime(state.quietHoursEnd),
                    ),
                )
            }
        }

        HorizontalDivider()
        OutlinedTextField(
            value = state.maxRepeats,
            onValueChange = { value -> update { it.copy(maxRepeats = value) } },
            label = { Text(stringResource(R.string.editor_max_repeats_label)) },
            isError = state.error == EditorError.INVALID_MAX_REPEATS,
            supportingText = if (state.error == EditorError.INVALID_MAX_REPEATS) {
                { Text(stringResource(R.string.editor_max_repeats_invalid)) }
            } else {
                null
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(
                checked = state.hasStopTime,
                onCheckedChange = { checked -> update { it.copy(hasStopTime = checked) } },
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.editor_stop_label),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
        }
        if (state.hasStopTime) {
            OutlinedButton(
                onClick = {
                    showTimePicker(context, state.stopTime) { picked ->
                        update { it.copy(stopTime = picked) }
                    }
                },
            ) {
                Text(
                    stringResource(R.string.editor_stop_time, formatTime(state.stopTime)),
                )
            }
        }
    }
}

@Composable
private fun TodoFields(state: EditorState, update: ((EditorState) -> EditorState) -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        DueField(
            label = stringResource(R.string.editor_due_label),
            value = state.dueAt,
            onSelect = { picked -> update { it.copy(dueAt = picked) } },
            onClear = { update { it.copy(dueAt = null) } },
            context = context,
        )
        DueField(
            label = stringResource(R.string.editor_soft_due_label),
            value = state.softDueAt,
            onSelect = { picked -> update { it.copy(softDueAt = picked) } },
            onClear = { update { it.copy(softDueAt = null) } },
            context = context,
        )
    }
}

@Composable
private fun DueField(
    label: String,
    value: LocalDateTime?,
    onSelect: (LocalDateTime) -> Unit,
    onClear: () -> Unit,
    context: Context,
) {
    Column {
        SectionTitle(label)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { pickDateTime(context, value, onSelect) }) {
                Text(
                    text = value?.let { formatDateTime(it) }
                        ?: stringResource(R.string.editor_set_due),
                )
            }
            if (value != null) {
                TextButton(onClick = onClear) { Text(stringResource(R.string.editor_clear)) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleSmall)
}

private fun timeFormatter(): DateTimeFormatter =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault())

private fun dateTimeFormatter(): DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(Locale.getDefault())

private fun formatTime(time: LocalTime): String = time.format(timeFormatter())

private fun formatDateTime(dateTime: LocalDateTime): String = dateTime.format(dateTimeFormatter())

private fun showTimePicker(context: Context, initial: LocalTime, onPicked: (LocalTime) -> Unit) {
    TimePickerDialog(
        context,
        { _, hour, minute -> onPicked(LocalTime.of(hour, minute)) },
        initial.hour,
        initial.minute,
        true,
    ).show()
}

private fun pickDateTime(
    context: Context,
    initial: LocalDateTime?,
    onPicked: (LocalDateTime) -> Unit,
) {
    val base = initial ?: LocalDateTime.now()
    DatePickerDialog(
        context,
        { _, year, month, day ->
            TimePickerDialog(
                context,
                { _, hour, minute -> onPicked(LocalDateTime.of(year, month + 1, day, hour, minute)) },
                base.hour,
                base.minute,
                true,
            ).show()
        },
        base.year,
        base.monthValue - 1,
        base.dayOfMonth,
    ).show()
}
