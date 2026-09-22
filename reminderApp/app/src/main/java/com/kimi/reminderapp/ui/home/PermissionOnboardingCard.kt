package com.kimi.reminderapp.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kimi.reminderapp.R
import com.kimi.reminderapp.onboarding.OnboardingPrompt
import com.kimi.reminderapp.onboarding.OnboardingState

@Composable
fun PermissionOnboardingCard(
    state: OnboardingState,
    onIssueAction: (OnboardingPrompt) -> Unit,
    onTestAlert: () -> Unit,
    onRemindLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.isEmpty) return

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.onboarding_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            if (state.progressTotal > 0) {
                Text(
                    text = stringResource(
                        R.string.onboarding_progress,
                        state.progressDone,
                        state.progressTotal,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            state.issues.forEach { issue ->
                OnboardingSection(issue = issue, onAction = { onIssueAction(issue) })
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onTestAlert) {
                    Text(stringResource(R.string.health_test_alert))
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onRemindLater) {
                    Text(stringResource(R.string.onboarding_remind_later))
                }
            }
        }
    }
}

@Composable
private fun OnboardingSection(issue: OnboardingPrompt, onAction: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(issueTitle(issue)),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (issue.isWarning) scheme.secondaryContainer else scheme.errorContainer,
                contentColor = if (issue.isWarning) {
                    scheme.onSecondaryContainer
                } else {
                    scheme.onErrorContainer
                },
            ) {
                Text(
                    text = stringResource(issueStatus(issue)),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Text(
            text = stringResource(issueDescription(issue)),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
        Button(onClick = onAction) {
            Text(stringResource(issueAction(issue)))
        }
    }
}

private fun issueTitle(issue: OnboardingPrompt): Int = when (issue) {
    OnboardingPrompt.NOTIFICATIONS -> R.string.settings_notifications_title
    OnboardingPrompt.REMINDER_CHANNEL -> R.string.health_channel_title
    OnboardingPrompt.REMINDER_CHANNEL_FGS -> R.string.health_fgs_title
    OnboardingPrompt.EXACT_ALARMS -> R.string.settings_exact_title
    OnboardingPrompt.FULL_SCREEN_INTENT -> R.string.settings_fsi_title
    OnboardingPrompt.BATTERY_OPTIMIZATION -> R.string.settings_battery_title
    OnboardingPrompt.RINGER -> R.string.health_ringer_title
    OnboardingPrompt.ALARM_VOLUME -> R.string.health_alarm_volume_title
}

private fun issueStatus(issue: OnboardingPrompt): Int = when (issue) {
    OnboardingPrompt.NOTIFICATIONS -> R.string.health_status_off
    OnboardingPrompt.REMINDER_CHANNEL, OnboardingPrompt.REMINDER_CHANNEL_FGS ->
        R.string.health_status_channel_off
    OnboardingPrompt.EXACT_ALARMS -> R.string.settings_exact_denied
    OnboardingPrompt.FULL_SCREEN_INTENT -> R.string.settings_fsi_denied
    OnboardingPrompt.BATTERY_OPTIMIZATION -> R.string.settings_battery_optimized
    OnboardingPrompt.RINGER -> R.string.health_status_silent
    OnboardingPrompt.ALARM_VOLUME -> R.string.health_status_volume_zero
}

private fun issueDescription(issue: OnboardingPrompt): Int = when (issue) {
    OnboardingPrompt.NOTIFICATIONS -> R.string.settings_notifications_desc
    OnboardingPrompt.REMINDER_CHANNEL -> R.string.health_channel_desc
    OnboardingPrompt.REMINDER_CHANNEL_FGS -> R.string.health_fgs_desc
    OnboardingPrompt.EXACT_ALARMS -> R.string.settings_exact_desc
    OnboardingPrompt.FULL_SCREEN_INTENT -> R.string.settings_fsi_desc
    OnboardingPrompt.BATTERY_OPTIMIZATION -> R.string.settings_battery_desc
    OnboardingPrompt.RINGER -> R.string.health_ringer_desc
    OnboardingPrompt.ALARM_VOLUME -> R.string.health_alarm_volume_desc
}

private fun issueAction(issue: OnboardingPrompt): Int = when (issue) {
    OnboardingPrompt.NOTIFICATIONS -> R.string.settings_notifications_action
    OnboardingPrompt.REMINDER_CHANNEL -> R.string.health_channel_action
    OnboardingPrompt.REMINDER_CHANNEL_FGS -> R.string.health_fgs_action
    OnboardingPrompt.EXACT_ALARMS -> R.string.settings_exact_action
    OnboardingPrompt.FULL_SCREEN_INTENT -> R.string.settings_fsi_action
    OnboardingPrompt.BATTERY_OPTIMIZATION -> R.string.settings_battery_action
    OnboardingPrompt.RINGER, OnboardingPrompt.ALARM_VOLUME -> R.string.health_sound_action
}
