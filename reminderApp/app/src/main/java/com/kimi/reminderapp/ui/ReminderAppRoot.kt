package com.kimi.reminderapp.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.kimi.reminderapp.ui.edit.TaskEditorScreen
import com.kimi.reminderapp.ui.home.HomeScreen
import com.kimi.reminderapp.ui.settings.SettingsScreen

@Composable
fun ReminderAppRoot(
    expandCheckInRequest: Int = 0,
    editTaskRequest: Int = 0,
    editTaskId: Long? = null,
) {
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editingTaskId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(editTaskRequest) {
        if (editTaskRequest > 0 && editTaskId != null) {
            editingTaskId = editTaskId
            showSettings = false
            editorOpen = true
        }
    }

    BackHandler(enabled = showSettings) {
        showSettings = false
    }

    when {
        showSettings -> SettingsScreen(onBack = { showSettings = false })
        editorOpen -> TaskEditorScreen(
            taskId = editingTaskId,
            onDone = {
                editorOpen = false
                editingTaskId = null
            },
            onBack = {
                editorOpen = false
                editingTaskId = null
            },
        )

        else -> HomeScreen(
            onAdd = {
                editingTaskId = null
                editorOpen = true
            },
            onEdit = { taskId ->
                editingTaskId = taskId
                editorOpen = true
            },
            onSettings = { showSettings = true },
            expandCheckInRequest = expandCheckInRequest,
        )
    }
}
