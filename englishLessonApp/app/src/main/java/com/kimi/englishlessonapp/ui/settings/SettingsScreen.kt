package com.kimi.englishlessonapp.ui.settings

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.res.Resources
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kimi.englishlessonapp.R
import com.kimi.englishlessonapp.backup.ApplyOutcome
import com.kimi.englishlessonapp.backup.ProgressBackupRepository
import com.kimi.englishlessonapp.backup.ProgressImportException
import com.kimi.englishlessonapp.backup.ProgressJson
import com.kimi.englishlessonapp.backup.SafDocumentWriter
import com.kimi.englishlessonapp.backup.SafIo
import com.kimi.englishlessonapp.backup.TsvExporter
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.data.local.content.PackEntity
import com.kimi.englishlessonapp.packs.InstallAction
import com.kimi.englishlessonapp.packs.PackFailureCode
import com.kimi.englishlessonapp.packs.PackImportCoordinator
import com.kimi.englishlessonapp.packs.PackImportResult
import com.kimi.englishlessonapp.packs.PackInstaller
import com.kimi.englishlessonapp.packs.UriPackImportSource
import com.kimi.englishlessonapp.prefs.PreferencesRepository
import com.kimi.englishlessonapp.prefs.UserPreferences
import com.kimi.englishlessonapp.reminder.Notifications
import com.kimi.englishlessonapp.reminder.ReminderScheduler
import com.kimi.englishlessonapp.reminder.ReminderStatus
import com.kimi.englishlessonapp.reminder.ReminderSystemSettings
import com.kimi.englishlessonapp.reminder.ReminderTime
import com.kimi.englishlessonapp.srs.CardState
import com.kimi.englishlessonapp.srs.ReviewCard
import com.kimi.englishlessonapp.srs.ReviewRepository
import com.kimi.englishlessonapp.ui.packTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Settings surface for Phase 3: pack import (SAF), pack uninstall with keep/delete progress,
 * JSON progress export/import (merge vs override), and TSV export for Anki.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    database: AppDatabase,
    preferences: PreferencesRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    val installer = remember(database) { PackInstaller(database) }
    val importCoordinator = remember(installer) { PackImportCoordinator(installer) }
    val backupRepository = remember(database, preferences) {
        ProgressBackupRepository(database, preferences)
    }

    val packs by database.contentDao().observePacks()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val packTitles = remember(packs) { packs.associate { it.packId to packTitle(it) } }
    val orphaned by database.overlayDao().observeOrphaned()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val prefs by preferences.preferences.collectAsStateWithLifecycle(initialValue = UserPreferences())

    var leeches by remember { mutableStateOf<List<CardState>>(emptyList()) }
    var stranded by remember { mutableStateOf<List<ReviewCard>>(emptyList()) }
    val reviewRepository = remember(database) { ReviewRepository(database) }
    val refreshLeeches: () -> Unit = {
        scope.launch {
            leeches = withContext(Dispatchers.IO) { reviewRepository.needsRedesign() }
            stranded = withContext(Dispatchers.IO) { reviewRepository.strandedProduction() }
        }
    }
    LaunchedEffect(database) { refreshLeeches() }

    var reminderTick by remember { mutableIntStateOf(0) }
    val reminderStatus by produceState<ReminderStatus?>(
        initialValue = null,
        prefs.dailyReminderEnabled,
        prefs.reminderTime,
        reminderTick,
    ) {
        value = withContext(Dispatchers.IO) {
            ReminderStatus.read(context, prefs.dailyReminderEnabled, prefs.reminderTime)
        }
    }
    val refreshReminder: () -> Unit = {
        scope.launch {
            val latest = preferences.preferences.first()
            val status = withContext(Dispatchers.IO) {
                ReminderStatus.read(context, latest.dailyReminderEnabled, latest.reminderTime)
            }
            ReminderScheduler.refresh(context, latest, status)
            reminderTick++
        }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { refreshReminder() }

    var statusMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmOverride by rememberSaveable { mutableStateOf(false) }
    val importViewModel: SettingsImportViewModel = viewModel()
    val pendingProgress = importViewModel.pendingSnapshot
    var uninstallTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    val uninstallTarget = packs.firstOrNull { it.packId == uninstallTargetId }

    val importPackLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            statusMessage = null
            val result = withContext(Dispatchers.IO) {
                importCoordinator.import(UriPackImportSource(context.contentResolver, uri))
            }
            statusMessage = importMessage(resources, result)
        }
    }

    val exportProgressLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val snapshot = backupRepository.snapshot()
                    val json = ProgressJson.encode(snapshot, Instant.now())
                    SafDocumentWriter(context.contentResolver)
                        .write(uri, json.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                statusMessage = resources.getString(R.string.settings_progress_exported)
            }.onFailure {
                statusMessage = resources.getString(R.string.settings_export_failed, it.message.orEmpty())
            }
        }
    }

    val importProgressLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val text = SafIo.readText(context.contentResolver, uri, SafIo.DEFAULT_PROGRESS_MAX_BYTES)
                    ProgressJson.decode(text)
                }
            }.onSuccess { snapshot ->
                importViewModel.setPending(snapshot)
            }.onFailure { error ->
                statusMessage = if (error is ProgressImportException) {
                    error.message
                } else {
                    resources.getString(R.string.settings_progress_import_failed, error.message.orEmpty())
                }
            }
        }
    }

    val exportTsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/tab-separated-values"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val cards = database.contentDao().getAllCards()
                    SafDocumentWriter(context.contentResolver).write(
                        uri,
                        TsvExporter.exportCards(cards).toByteArray(Charsets.UTF_8),
                    )
                }
            }.onSuccess {
                statusMessage = resources.getString(R.string.settings_tsv_exported)
            }.onFailure {
                statusMessage = resources.getString(R.string.settings_export_failed, it.message.orEmpty())
            }
        }
    }

    pendingProgress?.let { snapshot ->
        ProgressImportDialog(
            onMerge = {
                scope.launch {
                    when (backupRepository.applyMerge(snapshot)) {
                        ApplyOutcome.APPLIED ->
                            statusMessage = resources.getString(R.string.settings_progress_imported_merged)
                        ApplyOutcome.PROGRESS_APPLIED_PREFS_FAILED ->
                            statusMessage = resources.getString(R.string.settings_progress_prefs_failed)
                    }
                    importViewModel.setPending(null)
                }
            },
            onOverride = { confirmOverride = true },
            onDismiss = { importViewModel.setPending(null) },
        )
        if (confirmOverride) {
            ConfirmDialog(
                title = stringResource(R.string.settings_override_confirm_title),
                body = stringResource(R.string.settings_override_confirm_body),
                confirmLabel = stringResource(R.string.settings_override_confirm),
                onConfirm = {
                    scope.launch {
                        when (backupRepository.applyOverride(snapshot)) {
                            ApplyOutcome.APPLIED ->
                                statusMessage = resources.getString(R.string.settings_progress_replaced)
                            ApplyOutcome.PROGRESS_APPLIED_PREFS_FAILED ->
                                statusMessage = resources.getString(R.string.settings_progress_prefs_failed)
                        }
                        confirmOverride = false
                        importViewModel.setPending(null)
                    }
                },
                onDismiss = { confirmOverride = false },
            )
        }
    }

    uninstallTarget?.let { pack ->
        UninstallDialog(
            packId = pack.packId,
            onKeep = {
                scope.launch {
                    withContext(Dispatchers.IO) { installer.uninstall(pack.packId, deleteProgress = false) }
                    uninstallTargetId = null
                    statusMessage = resources.getString(R.string.settings_uninstalled_keep, pack.packId)
                }
            },
            onDelete = {
                scope.launch {
                    withContext(Dispatchers.IO) { installer.uninstall(pack.packId, deleteProgress = true) }
                    uninstallTargetId = null
                    statusMessage = resources.getString(R.string.settings_uninstalled_delete, pack.packId)
                }
            },
            onDismiss = { uninstallTargetId = null },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text(stringResource(R.string.settings_back)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            statusMessage?.let { message ->
                item { Text(message, style = MaterialTheme.typography.bodyMedium) }
            }

            item {
                Button(onClick = { importPackLauncher.launch(arrayOf("*/*")) }) {
                    Text(stringResource(R.string.settings_import_pack))
                }
            }
            item {
                Button(onClick = { exportProgressLauncher.launch("progress.json") }) {
                    Text(stringResource(R.string.settings_export_progress))
                }
            }
            item {
                OutlinedButton(onClick = {
                    importProgressLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }) {
                    Text(stringResource(R.string.settings_import_progress))
                }
            }
            item {
                Button(onClick = { exportTsvLauncher.launch("english-lessons.tsv") }) {
                    Text(stringResource(R.string.settings_export_tsv))
                }
            }

            item {
                Text(
                    stringResource(R.string.settings_study_limits),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            item {
                StepperRow(
                    label = stringResource(R.string.settings_new_cards_per_day),
                    value = prefs.newCardsPerDay,
                    min = UserPreferences.MIN_NEW_CARDS_PER_DAY,
                    max = UserPreferences.MAX_NEW_CARDS_PER_DAY,
                    onChange = { scope.launch { preferences.setNewCardsPerDay(it) } },
                )
            }
            item {
                StepperRow(
                    label = stringResource(R.string.settings_reviews_per_day),
                    value = prefs.reviewsPerDay,
                    min = UserPreferences.MIN_REVIEWS_PER_DAY,
                    max = UserPreferences.MAX_REVIEWS_PER_DAY,
                    onChange = { scope.launch { preferences.setReviewsPerDay(it) } },
                )
            }
            item {
                val message = if (prefs.throttleActive) {
                    stringResource(R.string.settings_throttle_active, prefs.throttleNewCap)
                } else {
                    stringResource(R.string.settings_throttle_inactive)
                }
                Text(message, style = MaterialTheme.typography.bodySmall)
            }

            item {
                Text(
                    stringResource(R.string.settings_role),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            item {
                val roleToggleDescription = stringResource(R.string.settings_role_toggle)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (prefs.role == UserPreferences.ROLE_TEACHER) {
                                R.string.settings_role_teacher
                            } else {
                                R.string.settings_role_learner
                            },
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = prefs.role == UserPreferences.ROLE_TEACHER,
                        modifier = Modifier.semantics { contentDescription = roleToggleDescription },
                        onCheckedChange = { teacher ->
                            scope.launch {
                                preferences.setRole(
                                    if (teacher) UserPreferences.ROLE_TEACHER else UserPreferences.ROLE_LEARNER,
                                )
                            }
                        },
                    )
                }
            }
            item {
                Text(stringResource(R.string.settings_role_hint), style = MaterialTheme.typography.bodySmall)
            }

            item {
                Text(
                    stringResource(R.string.settings_reminder),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            item {
                val reminderToggleDescription = stringResource(R.string.settings_reminder_enable)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.settings_reminder_enable), modifier = Modifier.weight(1f))
                    Switch(
                        checked = prefs.dailyReminderEnabled,
                        modifier = Modifier.semantics { contentDescription = reminderToggleDescription },
                        onCheckedChange = { enabled ->
                            scope.launch { preferences.setDailyReminderEnabled(enabled) }
                            if (enabled && Notifications.needsPermissionRequest(context)) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                refreshReminder()
                            }
                        },
                    )
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.settings_reminder_time), modifier = Modifier.weight(1f))
                    Text(prefs.reminderTime)
                    TextButton(
                        modifier = Modifier.heightIn(min = 48.dp),
                        onClick = {
                            showTimePicker(context, ReminderTime.parse(prefs.reminderTime)) { hour, minute ->
                                scope.launch {
                                    preferences.setReminderTime(String.format(Locale.US, "%02d:%02d", hour, minute))
                                }
                                refreshReminder()
                            }
                        },
                    ) { Text(stringResource(R.string.settings_reminder_pick_time)) }
                }
            }
            item {
                val status = reminderStatus
                val statusLine = when {
                    status == null -> null
                    !status.enabled -> resources.getString(R.string.settings_reminder_status_off)
                    !status.permissionGranted || !status.notificationsEnabled ->
                        resources.getString(R.string.settings_reminder_permission_blocked)
                    !status.channelEnabled -> resources.getString(R.string.settings_reminder_channel_blocked)
                    else -> resources.getString(R.string.settings_reminder_status_on)
                }
                Column {
                    statusLine?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    status?.nextTrigger?.let { next ->
                        Text(
                            resources.getString(R.string.settings_reminder_next, formatNextReminder(next)),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        stringResource(R.string.settings_reminder_explanation),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (status != null && status.enabled && !status.schedulable) {
                        TextButton(
                            modifier = Modifier.heightIn(min = 48.dp),
                            onClick = { context.startActivity(ReminderSystemSettings.route(context, status)) },
                        ) { Text(stringResource(R.string.settings_reminder_open_settings)) }
                    }
                }
            }

            if (prefs.role == UserPreferences.ROLE_TEACHER) {
            item {
                Text(
                    stringResource(R.string.settings_needs_redesign),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (leeches.isEmpty() && stranded.isEmpty()) {
                item { Text(stringResource(R.string.settings_needs_redesign_none)) }
            } else {
                items(leeches, key = { it.cardKey }) { state ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(state.cardKey, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { reviewRepository.unsuspend(state.cardKey) }
                                refreshLeeches()
                            }
                        }) {
                            Text(stringResource(R.string.review_unsuspend))
                        }
                    }
                }
                items(stranded, key = { "stranded:${it.cardKey}" }) { card ->
                    Text(
                        text = stringResource(R.string.review_stranded_production, card.cardKey),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            }

            item {
                Text(
                    stringResource(R.string.settings_packs),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (packs.isEmpty()) {
                item { Text(stringResource(R.string.settings_no_packs)) }
            } else {
                items(packs, key = { it.packId }) { pack ->
                    PackRow(
                        title = packTitles[pack.packId] ?: pack.packId,
                        pack = pack,
                        onUninstall = { uninstallTargetId = pack.packId },
                    )
                }
            }

            item {
                Text(
                    stringResource(R.string.settings_orphaned),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (orphaned.isEmpty()) {
                item { Text(stringResource(R.string.settings_orphaned_none)) }
            } else {
                items(orphaned, key = { it.cardKey }) { state ->
                    Text(state.cardKey, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun PackRow(title: String, pack: PackEntity, onUninstall: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.settings_pack_version, pack.packVersion),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            if (!pack.isBundled) {
                TextButton(onClick = onUninstall) { Text(stringResource(R.string.settings_uninstall)) }
            }
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        TextButton(
            onClick = { onChange((value - 1).coerceAtLeast(min)) },
            enabled = value > min,
        ) { Text(stringResource(R.string.stepper_decrement)) }
        Text(value.toString())
        TextButton(
            onClick = { onChange((value + 1).coerceAtMost(max)) },
            enabled = value < max,
        ) { Text(stringResource(R.string.stepper_increment)) }
    }
}

@Composable
private fun ProgressImportDialog(
    onMerge: () -> Unit,
    onOverride: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_progress_import_title)) },
        text = { Text(stringResource(R.string.settings_progress_import_body)) },
        confirmButton = {
            Button(onClick = onMerge) { Text(stringResource(R.string.settings_progress_merge)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onOverride) {
                    Text(stringResource(R.string.settings_progress_override))
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
            }
        },
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { Button(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
        },
    )
}

@Composable
private fun UninstallDialog(
    packId: String,
    onKeep: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_uninstall_title, packId)) },
        text = { Text(stringResource(R.string.settings_uninstall_body)) },
        confirmButton = {
            Button(onClick = onKeep) { Text(stringResource(R.string.settings_uninstall_keep)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.settings_uninstall_delete))
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) }
            }
        },
    )
}

private fun importMessage(resources: Resources, result: PackImportResult): String = when (result) {
    is PackImportResult.Installed -> when (result.action) {
        InstallAction.FRESH -> resources.getString(
            R.string.settings_import_installed,
            result.packId,
            result.version,
            result.lessonCount,
        )

        InstallAction.REIMPORTED -> resources.getString(
            R.string.settings_import_reimported,
            result.packId,
            result.version,
        )

        InstallAction.UPGRADED -> resources.getString(
            R.string.settings_import_upgraded,
            result.packId,
            result.version,
        )
    }

    is PackImportResult.Rejected -> when (result.code) {
        PackFailureCode.WRONG_FILE_TYPE -> resources.getString(R.string.settings_import_wrong_type)
        PackFailureCode.NOT_A_ZIP -> resources.getString(R.string.settings_import_not_zip)
        PackFailureCode.READ_FAILED -> resources.getString(R.string.settings_import_read_failed)
        PackFailureCode.DOWNGRADE -> resources.getString(R.string.settings_import_downgrade)
        PackFailureCode.NEEDS_NEWER_APP -> resources.getString(R.string.settings_import_newer_app)
        PackFailureCode.CHECKSUM_MISMATCH -> resources.getString(R.string.settings_import_checksum)
        PackFailureCode.UNSAFE_ENTRY,
        PackFailureCode.NOT_ALLOWED_ENTRY,
        PackFailureCode.DUPLICATE_ENTRY,
        -> resources.getString(R.string.settings_import_unsafe)

        PackFailureCode.MALFORMED_JSON,
        PackFailureCode.INVALID_LESSON,
        PackFailureCode.INVALID_PACK_ID,
        PackFailureCode.MISSING_MANIFEST,
        PackFailureCode.MISSING_LESSON_FILE,
        -> resources.getString(R.string.settings_import_schema)

        else -> resources.getString(R.string.settings_import_other, result.detail.orEmpty())
    }
}

private fun showTimePicker(context: Context, initial: LocalTime, onPicked: (Int, Int) -> Unit) {
    TimePickerDialog(context, { _, hour, minute -> onPicked(hour, minute) }, initial.hour, initial.minute, true).show()
}

private fun formatNextReminder(instant: Instant): String =
    instant.atZone(ZoneId.systemDefault()).format(
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(Locale.getDefault()),
    )
