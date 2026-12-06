package com.kimi.englishlessonapp.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kimi.englishlessonapp.R
import com.kimi.englishlessonapp.prefs.UserPreferences

/**
 * First-run two-role onboarding (SPEC "Onboarding & roles"): the learner picks **Learner** or
 * **Teacher**, defaulting to Learner per the v1 constants. The choice is persisted with the
 * "onboarding complete" flag, so it is never shown again.
 */
@Composable
fun OnboardingScreen(
    onDone: (String) -> Unit,
    modifier: Modifier = Modifier,
    defaultRole: String = UserPreferences.ROLE_LEARNER,
) {
    var selected by rememberSaveable {
        mutableStateOf(if (defaultRole == UserPreferences.ROLE_TEACHER) UserPreferences.ROLE_TEACHER else UserPreferences.ROLE_LEARNER)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.onboarding_title), style = MaterialTheme.typography.headlineMedium)
        Text(
            text = stringResource(R.string.onboarding_body),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 8.dp, bottom = 16.dp),
        )

        Column(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RoleOption(
                title = stringResource(R.string.onboarding_learner),
                description = stringResource(R.string.onboarding_learner_desc),
                selected = selected == UserPreferences.ROLE_LEARNER,
                onSelect = { selected = UserPreferences.ROLE_LEARNER },
            )
            RoleOption(
                title = stringResource(R.string.onboarding_teacher),
                description = stringResource(R.string.onboarding_teacher_desc),
                selected = selected == UserPreferences.ROLE_TEACHER,
                onSelect = { selected = UserPreferences.ROLE_TEACHER },
            )
        }

        val roleLabel = stringResource(
            if (selected == UserPreferences.ROLE_TEACHER) R.string.onboarding_teacher else R.string.onboarding_learner,
        )
        val continueDescription = stringResource(R.string.onboarding_continue_as, roleLabel)
        Button(
            onClick = { onDone(selected) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp)
                .semantics { contentDescription = continueDescription },
        ) {
            Text(stringResource(R.string.onboarding_continue))
        }
    }
}

@Composable
private fun RoleOption(
    title: String,
    description: String,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val selectedLabel = stringResource(R.string.onboarding_selected)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .semantics { contentDescription = if (selected) "$title, $selectedLabel" else title },
        border = if (selected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null, modifier = Modifier.clearAndSetSemantics { })
            Column(Modifier.padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
