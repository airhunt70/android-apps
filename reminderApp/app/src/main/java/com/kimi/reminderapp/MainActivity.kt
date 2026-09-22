package com.kimi.reminderapp

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kimi.reminderapp.data.ReviewStore
import com.kimi.reminderapp.notifications.Notifications
import com.kimi.reminderapp.ui.ReminderAppRoot
import com.kimi.reminderapp.ui.theme.ReminderAppTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var expandCheckInRequest by mutableIntStateOf(0)
    private var editTaskRequest by mutableIntStateOf(0)
    private var editTaskId by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                ReviewStore(applicationContext).markReviewed(System.currentTimeMillis())
            }.onFailure { error ->
                Log.e(TAG, "Failed to persist the review timestamp", error)
            }
        }
        setContent {
            ReminderAppTheme {
                ReminderAppRoot(
                    expandCheckInRequest = expandCheckInRequest,
                    editTaskRequest = editTaskRequest,
                    editTaskId = editTaskId,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent != null && intent.getBooleanExtra(Notifications.EXTRA_EXPAND_CHECK_IN, false)) {
            intent.removeExtra(Notifications.EXTRA_EXPAND_CHECK_IN)
            expandCheckInRequest++
        }
        val taskId = intent?.getLongExtra(Notifications.EXTRA_EDIT_TASK_ID, -1L) ?: -1L
        if (taskId > 0) {
            intent?.removeExtra(Notifications.EXTRA_EDIT_TASK_ID)
            editTaskId = taskId
            editTaskRequest++
        }
    }

    private companion object {
        const val TAG = "MainActivity"
    }
}
