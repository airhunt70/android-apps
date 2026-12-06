package com.kimi.englishlessonapp.ui.review

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kimi.englishlessonapp.R
import com.kimi.englishlessonapp.content.CardType
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.prefs.PreferencesRepository
import com.kimi.englishlessonapp.srs.CardState
import com.kimi.englishlessonapp.srs.Grade
import com.kimi.englishlessonapp.srs.GradeResult
import com.kimi.englishlessonapp.srs.QueueItem
import com.kimi.englishlessonapp.srs.ReviewCard
import com.kimi.englishlessonapp.srs.ReviewOperations
import com.kimi.englishlessonapp.srs.ReviewRepository
import com.kimi.englishlessonapp.srs.ReviewSession
import com.kimi.englishlessonapp.srs.ScheduleResult
import com.kimi.englishlessonapp.ui.A11y
import com.kimi.englishlessonapp.ui.reader.KeepScreenOn
import com.kimi.englishlessonapp.ui.reader.SlowToggle
import com.kimi.englishlessonapp.ui.reader.rememberReaderAudio
import com.kimi.englishlessonapp.ui.theme.GradeAgain
import com.kimi.englishlessonapp.ui.theme.GradeEasy
import com.kimi.englishlessonapp.ui.theme.GradeGood
import com.kimi.englishlessonapp.ui.theme.GradeHard
import com.kimi.englishlessonapp.ui.theme.LocalReduceMotion
import java.time.Instant
import kotlinx.coroutines.launch

/**
 * The rebuilt Review tab (SPEC "Review screen (rebuilt)"):
 * whole-card reveal, a thumb-zone grade row whose buttons show the scheduler's actual next-interval
 * label, colorblind-safe grading (color + glyph + label), optional swipe, within-session undo, and
 * per-type audio placement. Teacher-only leech management respects the role preference.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    database: AppDatabase,
    preferences: PreferencesRepository,
    role: String,
    modifier: Modifier = Modifier,
    operations: ReviewOperations = remember(database) { ReviewRepository(database) },
) {
    val prefs by preferences.preferences.collectAsStateWithLifecycle(initialValue = null)
    val audio = rememberReaderAudio()
    val tts by audio.controller.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var session by remember { mutableStateOf<ReviewSession?>(null) }
    var current by remember { mutableStateOf<QueueItem?>(null) }
    var canUndo by remember { mutableStateOf(false) }
    var studied by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    var revealed by rememberSaveable { mutableStateOf(false) }
    var leeches by remember { mutableStateOf<List<CardState>>(emptyList()) }
    var stranded by remember { mutableStateOf<List<ReviewCard>>(emptyList()) }
    var grading by remember { mutableStateOf(false) }

    val reload: () -> Unit = {
        val activePrefs = prefs
        if (activePrefs != null) {
            scope.launch {
                val built = operations.buildSession(activePrefs)
                preferences.setThrottle(
                    built.throttle.throttleActive,
                    built.throttle.newCardCap,
                    built.throttle.evaluatedOn.toString(),
                )
                session = built.session
                current = built.session.current()
                canUndo = built.session.canUndo
                studied = 0
                revealed = false
                leeches = operations.needsRedesign()
                stranded = operations.strandedProduction()
                ready = true
            }
        }
    }
    // Build the sitting only after the real preferences have been emitted (a cold start must not
    // read the defaults), and only once — later preference changes must not reset a sitting mid-review.
    LaunchedEffect(prefs) {
        if (prefs != null && !ready) reload()
    }

    val grade: (Grade) -> Unit = { value ->
        val active = session
        val displayed = current
        if (!grading && active != null && displayed != null) {
            grading = true
            scope.launch {
                try {
                    val result = operations.grade(
                        session = active,
                        grade = value,
                        expectedCardKey = displayed.card.cardKey,
                    )
                    if (result is GradeResult.Applied) {
                        current = active.current()
                        canUndo = active.canUndo
                        studied += 1
                        revealed = false
                    }
                } finally {
                    grading = false
                }
            }
        }
    }
    val undo: () -> Unit = {
        val active = session
        if (!grading && active != null) {
            grading = true
            scope.launch {
                try {
                    operations.undo(active)
                    current = active.current()
                    canUndo = active.canUndo
                    studied = (studied - 1).coerceAtLeast(0)
                    revealed = false
                } finally {
                    grading = false
                }
            }
        }
    }

    KeepScreenOn(prefs?.keepScreenOn == true)
    val reduceMotion = LocalReduceMotion.current
    Scaffold(
            modifier = modifier.fillMaxSize(),
            topBar = { TopAppBar(title = { Text(stringResource(R.string.review_title)) }) },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (!ready) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.review_loading))
                    }
                    return@Column
                }
                val item = current
                if (item == null) {
                    SessionComplete(studied = studied, onStudyAgain = reload)
                } else {
                    val previews = Grade.entries.associateWith { value ->
                        session?.preview(value, Instant.now())
                    }
                    if (ReviewAccess.canSeeTeacherContent(role)) {
                        NeedsRedesignPanel(
                            leeches = leeches,
                            stranded = stranded,
                            onUnsuspend = { key ->
                                scope.launch {
                                    operations.unsuspend(key)
                                    leeches = operations.needsRedesign()
                                }
                            },
                        )
                    }
                    CardStage(
                        item = item,
                        revealed = revealed,
                        previews = previews,
                        slow = tts.slow,
                        playEnabled = tts.status.canSpeak,
                        gradeEnabled = !grading,
                        reduceMotion = reduceMotion,
                        onReveal = { revealed = true },
                        onPlay = { text -> audio.play(text) },
                        onToggleSlow = { audio.controller.setSlow(it) },
                        onGrade = grade,
                        onUndo = undo,
                        canUndo = canUndo,
                    )
                }
            }
        }
}

@Composable
private fun CardStage(
    item: QueueItem,
    revealed: Boolean,
    previews: Map<Grade, ScheduleResult?>,
    slow: Boolean,
    playEnabled: Boolean,
    gradeEnabled: Boolean,
    reduceMotion: Boolean,
    onReveal: () -> Unit,
    onPlay: (String) -> Unit,
    onToggleSlow: (Boolean) -> Unit,
    onGrade: (Grade) -> Unit,
    onUndo: () -> Unit,
    canUndo: Boolean,
) {
    val card = item.card
    val view = CardView.of(card.type, card.prompt, card.answer, card.audioText, revealed)
    val audioFirst = card.type == CardType.AUDIO_FIRST
    val revealA11y = stringResource(R.string.review_tap_to_reveal)

    LaunchedEffect(card.cardKey, revealed) {
        if (view.autoPlayAudio && !revealed) view.frontAudioText?.let(onPlay)
    }

    val thresholdPx = with(LocalDensity.current) { SWIPE_THRESHOLD.toPx() }
    var drag by remember(card.cardKey) { mutableFloatStateOf(0f) }
    val onSwipe by rememberUpdatedState<(Float) -> Unit> { distance ->
        if (revealed) {
            when {
                distance <= -thresholdPx -> onGrade(Grade.AGAIN)
                distance >= thresholdPx -> onGrade(Grade.GOOD)
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(16.dp)
                .clickable(enabled = !revealed, onClick = onReveal)
                .semantics {
                    if (!revealed) contentDescription = revealA11y
                }
                .pointerInput(card.cardKey, revealed, reduceMotion) {
                    if (reduceMotion || !revealed) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            onSwipe(drag)
                            drag = 0f
                        },
                        onHorizontalDrag = { _, delta -> drag += delta },
                    )
                },
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                shape = MaterialTheme.shapes.large,
                tonalElevation = 3.dp,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (audioFirst) {
                        if (!revealed) {
                            Text(
                                text = stringResource(R.string.review_audio_first_hint),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            Text(
                                text = view.frontText,
                                style = MaterialTheme.typography.headlineMedium,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        AudioControls(card.audioText, slow, playEnabled, onPlay, onToggleSlow)
                    } else {
                        Text(
                            text = view.frontText,
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                        )
                        if (revealed) {
                            Spacer(Modifier.height(16.dp))
                            HorizontalDivider()
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.review_answer),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Text(
                                text = view.answerText,
                                style = MaterialTheme.typography.headlineSmall,
                                textAlign = TextAlign.Center,
                            )
                            if (view.answerAudioText != null) {
                                Spacer(Modifier.height(12.dp))
                                AudioControls(view.answerAudioText, slow, playEnabled, onPlay, onToggleSlow)
                            }
                        }
                    }
                }
            }
        }

        if (revealed) {
            GradeRow(previews = previews, onGrade = onGrade, enabled = gradeEnabled)
            Text(
                text = stringResource(R.string.review_swipe_hint),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                textAlign = TextAlign.Center,
            )
            if (canUndo) {
                TextButton(onClick = onUndo, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.review_undo))
                }
            }
        } else {
            Text(
                text = stringResource(R.string.review_tap_to_reveal),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AudioControls(
    audioText: String?,
    slow: Boolean,
    playEnabled: Boolean,
    onPlay: (String) -> Unit,
    onToggleSlow: (Boolean) -> Unit,
) {
    if (audioText.isNullOrBlank()) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextButton(onClick = { onPlay(audioText) }, enabled = playEnabled) {
            Text(stringResource(R.string.review_replay))
        }
        SlowToggle(slow = slow, onToggle = onToggleSlow)
    }
}

@Composable
private fun GradeRow(
    previews: Map<Grade, ScheduleResult?>,
    onGrade: (Grade) -> Unit,
    enabled: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        gradeVisuals().forEach { visual ->
            GradeButton(
                visual = visual,
                intervalLabel = previews[visual.grade]?.label.orEmpty(),
                enabled = enabled,
                onClick = { onGrade(visual.grade) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun GradeButton(
    visual: GradeVisual,
    intervalLabel: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(visual.labelRes)
    val resources = LocalResources.current
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { contentDescription = A11y.gradeButton(resources, label, intervalLabel) },
        colors = ButtonDefaults.buttonColors(containerColor = visual.color, contentColor = Color.White),
        contentPadding = PaddingValues(vertical = 10.dp, horizontal = 4.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = visual.glyph, style = MaterialTheme.typography.titleMedium)
            Text(text = label, style = MaterialTheme.typography.labelMedium)
            if (intervalLabel.isNotEmpty()) {
                Text(text = intervalLabel, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private data class GradeVisual(
    val grade: Grade,
    val glyph: String,
    val color: Color,
    val labelRes: Int,
)

private fun gradeVisuals(): List<GradeVisual> = listOf(
    GradeVisual(Grade.AGAIN, "\u21BB", GradeAgain, R.string.review_grade_again),
    GradeVisual(Grade.HARD, "\u2193", GradeHard, R.string.review_grade_hard),
    GradeVisual(Grade.GOOD, "\u2192", GradeGood, R.string.review_grade_good),
    GradeVisual(Grade.EASY, "\u2605", GradeEasy, R.string.review_grade_easy),
)

@Composable
private fun NeedsRedesignPanel(
    leeches: List<CardState>,
    stranded: List<ReviewCard>,
    onUnsuspend: (String) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(
                text = stringResource(R.string.review_needs_redesign),
                style = MaterialTheme.typography.titleSmall,
            )
            if (leeches.isEmpty() && stranded.isEmpty()) {
                Text(stringResource(R.string.review_needs_redesign_empty))
            } else {
                leeches.forEach { state ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = state.cardKey,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onUnsuspend(state.cardKey) }) {
                            Text(stringResource(R.string.review_unsuspend))
                        }
                    }
                }
                stranded.forEach { card ->
                    Text(
                        text = stringResource(R.string.review_stranded_production, card.cardKey),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionComplete(studied: Int, onStudyAgain: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.review_session_complete), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.review_session_studied, studied))
        Spacer(Modifier.height(16.dp))
        Button(onClick = onStudyAgain) { Text(stringResource(R.string.review_study_again)) }
    }
}

private val SWIPE_THRESHOLD = 72.dp
