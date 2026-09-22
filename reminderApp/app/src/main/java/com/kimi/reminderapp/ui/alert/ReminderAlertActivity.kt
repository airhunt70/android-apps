package com.kimi.reminderapp.ui.alert

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kimi.reminderapp.MainActivity
import com.kimi.reminderapp.R
import com.kimi.reminderapp.notifications.NotificationActionReceiver
import com.kimi.reminderapp.notifications.Notifications
import com.kimi.reminderapp.ui.theme.ReminderAppTheme

/**
 * Full-screen alert shown over the lock screen. It only dispatches the same broadcast actions the
 * notification uses, so completion and undo stay centralized in [NotificationActionReceiver].
 * Skip always requires an explicit confirmation here.
 */
class ReminderAlertActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
        )
        val occurrenceId = intent.getLongExtra(Notifications.EXTRA_OCCURRENCE_ID, -1L)
        val taskId = intent.getLongExtra(Notifications.EXTRA_TASK_ID, -1L)
        val title = intent.getStringExtra(Notifications.EXTRA_TASK_TITLE)
            ?: getString(R.string.app_name)
        val confirmSkip = intent.getBooleanExtra(Notifications.EXTRA_CONFIRM_SKIP, false)
        if (occurrenceId <= 0) {
            finish()
            return
        }
        setContent {
            ReminderAppTheme {
                ReminderAlertScreen(
                    title = title,
                    confirmSkip = confirmSkip,
                    onTaken = { send(occurrenceId, Notifications.ACTION_TAKEN) },
                    onSkipConfirmed = { send(occurrenceId, Notifications.ACTION_SKIP) },
                    onSnooze = { send(occurrenceId, Notifications.ACTION_SNOOZE) },
                    onOpenApp = { openEditor(taskId) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    private fun send(occurrenceId: Long, action: String) {
        sendBroadcast(
            Intent(this, NotificationActionReceiver::class.java)
                .setAction(action)
                .putExtra(Notifications.EXTRA_OCCURRENCE_ID, occurrenceId),
        )
        finish()
    }

    private fun openEditor(taskId: Long) {
        if (taskId > 0) {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(Notifications.EXTRA_EDIT_TASK_ID, taskId),
            )
        }
        finish()
    }
}

@Composable
private fun ReminderAlertScreen(
    title: String,
    confirmSkip: Boolean,
    onTaken: () -> Unit,
    onSkipConfirmed: () -> Unit,
    onSnooze: () -> Unit,
    onOpenApp: () -> Unit,
) {
    var showSkipConfirm by rememberSaveable { mutableStateOf(confirmSkip) }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.alert_title),
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(32.dp))
            Button(onClick = onTaken, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.notification_action_taken))
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = { showSkipConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.notification_action_skip))
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onSnooze, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.notification_action_snooze))
            }
            Spacer(Modifier.height(24.dp))
            TextButton(onClick = onOpenApp) {
                Text(stringResource(R.string.alert_open_app))
            }
        }
    }
    if (showSkipConfirm) {
        AlertDialog(
            onDismissRequest = { showSkipConfirm = false },
            title = { Text(stringResource(R.string.alert_confirm_skip_title)) },
            text = { Text(stringResource(R.string.alert_confirm_skip_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSkipConfirm = false
                        onSkipConfirmed()
                    },
                ) {
                    Text(stringResource(R.string.alert_confirm_skip_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSkipConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
