@file:Suppress("ObsoleteSdkInt")

package com.kimi.reminderapp.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kimi.reminderapp.R
import com.kimi.reminderapp.notifications.NotificationChannels
import com.kimi.reminderapp.notifications.Notifications
import com.kimi.reminderapp.scheduling.Permissions
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var appNotificationsEnabled by remember {
        mutableStateOf(Permissions.notificationsAppEnabled(context))
    }
    var reminderChannelEnabled by remember {
        mutableStateOf(Permissions.reminderChannelEnabled(context))
    }
    var fgsChannelEnabled by remember {
        mutableStateOf(Permissions.reminderFgsChannelEnabled(context))
    }
    var exactAlarmsAllowed by remember {
        mutableStateOf(Permissions.canScheduleExactAlarms(context))
    }
    var batteryExempt by remember {
        mutableStateOf(Permissions.ignoringBatteryOptimizations(context))
    }
    var fullScreenIntentAllowed by remember {
        mutableStateOf(Permissions.canUseFullScreenIntent(context))
    }
    var ringerSilentOrVibrate by remember {
        mutableStateOf(Permissions.ringerSilentOrVibrate(context))
    }
    var alarmVolumeZero by remember {
        mutableStateOf(Permissions.alarmVolumeZero(context))
    }

    fun refresh() {
        appNotificationsEnabled = Permissions.notificationsAppEnabled(context)
        reminderChannelEnabled = Permissions.reminderChannelEnabled(context)
        fgsChannelEnabled = Permissions.reminderFgsChannelEnabled(context)
        exactAlarmsAllowed = Permissions.canScheduleExactAlarms(context)
        batteryExempt = Permissions.ignoringBatteryOptimizations(context)
        fullScreenIntentAllowed = Permissions.canUseFullScreenIntent(context)
        ringerSilentOrVibrate = Permissions.ringerSilentOrVibrate(context)
        alarmVolumeZero = Permissions.alarmVolumeZero(context)
    }

    val activity = Permissions.findActivity(context)
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        refresh()
        if (!granted && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.POST_NOTIFICATIONS,
            )
        ) {
            // Permanently denied: the system dialog will not reappear, so send the user to the
            // app's notification settings instead of silently doing nothing.
            Permissions.openNotificationSettings(context)
        }
    }
    val canRequestNotifications = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val fullScreenIntentRequired =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    val testAlertSentMessage = stringResource(R.string.snackbar_test_alert_sent)
    val testAlertBlockedMessage = stringResource(R.string.snackbar_test_alert_blocked)

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PermissionCard(
                title = stringResource(R.string.settings_notifications_title),
                granted = appNotificationsEnabled,
                grantedLabel = stringResource(R.string.settings_notifications_granted),
                deniedLabel = stringResource(R.string.settings_notifications_denied),
                description = stringResource(R.string.settings_notifications_desc),
                actionLabel = stringResource(
                    if (canRequestNotifications) {
                        R.string.settings_notifications_action
                    } else {
                        R.string.settings_notifications_settings_action
                    },
                ),
                onAction = {
                    if (canRequestNotifications) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        Permissions.openNotificationSettings(context)
                    }
                },
                showAction = !appNotificationsEnabled,
            )

            PermissionCard(
                title = stringResource(R.string.settings_channel_title),
                granted = reminderChannelEnabled,
                grantedLabel = stringResource(R.string.settings_channel_on),
                deniedLabel = stringResource(R.string.settings_channel_off),
                description = stringResource(R.string.settings_channel_desc),
                actionLabel = stringResource(R.string.settings_channel_action),
                onAction = {
                    Permissions.openChannelSettings(context, NotificationChannels.REMINDER_ALARM)
                },
                showAction = !reminderChannelEnabled,
            )

            PermissionCard(
                title = stringResource(R.string.settings_fgs_channel_title),
                granted = fgsChannelEnabled,
                grantedLabel = stringResource(R.string.settings_channel_on),
                deniedLabel = stringResource(R.string.settings_channel_off),
                description = stringResource(R.string.settings_fgs_channel_desc),
                actionLabel = stringResource(R.string.settings_channel_action),
                onAction = {
                    Permissions.openChannelSettings(
                        context,
                        NotificationChannels.REMINDER_ALARM_FGS,
                    )
                },
                showAction = !fgsChannelEnabled,
            )

            PermissionCard(
                title = stringResource(R.string.settings_exact_title),
                granted = exactAlarmsAllowed,
                grantedLabel = stringResource(R.string.settings_exact_granted),
                deniedLabel = stringResource(R.string.settings_exact_denied),
                description = stringResource(R.string.settings_exact_desc),
                actionLabel = stringResource(R.string.settings_exact_action),
                onAction = { Permissions.openExactAlarmSettings(context) },
                showAction = !exactAlarmsAllowed,
            )

            PermissionCard(
                title = stringResource(R.string.settings_fsi_title),
                granted = fullScreenIntentAllowed,
                grantedLabel = stringResource(
                    if (fullScreenIntentRequired) {
                        R.string.settings_fsi_granted
                    } else {
                        R.string.settings_fsi_not_required
                    },
                ),
                deniedLabel = stringResource(R.string.settings_fsi_denied),
                description = stringResource(
                    if (fullScreenIntentRequired) {
                        R.string.settings_fsi_desc
                    } else {
                        R.string.settings_fsi_desc_auto
                    },
                ),
                actionLabel = stringResource(R.string.settings_fsi_action),
                onAction = { Permissions.openFullScreenIntentSettings(context) },
                showAction = fullScreenIntentRequired && !fullScreenIntentAllowed,
            )

            PermissionCard(
                title = stringResource(R.string.settings_battery_title),
                granted = batteryExempt,
                grantedLabel = stringResource(R.string.settings_battery_exempt),
                deniedLabel = stringResource(R.string.settings_battery_optimized),
                description = stringResource(R.string.settings_battery_desc),
                actionLabel = stringResource(R.string.settings_battery_action),
                onAction = { Permissions.openBatteryOptimizationSettings(context) },
                showAction = !batteryExempt,
            )

            ActionCard(
                title = stringResource(R.string.settings_test_alert_title),
                description = stringResource(R.string.settings_test_alert_desc),
                actionLabel = stringResource(R.string.settings_test_alert_action),
                onAction = {
                    val sent = Notifications.showTestAlert(context)
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            if (sent) testAlertSentMessage else testAlertBlockedMessage,
                        )
                    }
                },
                warning = false,
            )

            if (ringerSilentOrVibrate || alarmVolumeZero) {
                ActionCard(
                    title = stringResource(R.string.settings_sound_title),
                    description = stringResource(R.string.settings_sound_desc),
                    actionLabel = stringResource(R.string.settings_sound_action),
                    onAction = { Permissions.openSoundSettings(context) },
                    warning = true,
                )
            }

            Text(
                text = stringResource(R.string.settings_degraded),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PermissionCard(
    title: String,
    granted: Boolean,
    grantedLabel: String,
    deniedLabel: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
    showAction: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (granted) scheme.primaryContainer else scheme.errorContainer,
                    contentColor = if (granted) {
                        scheme.onPrimaryContainer
                    } else {
                        scheme.onErrorContainer
                    },
                ) {
                    Text(
                        text = if (granted) grantedLabel else deniedLabel,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (showAction) {
                Button(
                    onClick = onAction,
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun ActionCard(
    title: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
    warning: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            Button(
                onClick = onAction,
                modifier = Modifier.padding(top = 12.dp),
                colors = if (warning) {
                    androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = scheme.secondaryContainer,
                        contentColor = scheme.onSecondaryContainer,
                    )
                } else {
                    androidx.compose.material3.ButtonDefaults.buttonColors()
                },
            ) {
                Text(actionLabel)
            }
        }
    }
}
