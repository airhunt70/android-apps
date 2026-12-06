package com.kimi.englishlessonapp.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kimi.englishlessonapp.R
import com.kimi.englishlessonapp.lesson.Cloze
import com.kimi.englishlessonapp.lesson.ClozeResult
import com.kimi.englishlessonapp.lesson.Lesson
import com.kimi.englishlessonapp.lesson.PracticeItem
import com.kimi.englishlessonapp.lesson.PracticeType
import com.kimi.englishlessonapp.lesson.SpeakLine
import com.kimi.englishlessonapp.prefs.UserPreferences
import com.kimi.englishlessonapp.ui.theme.GradeAgain
import com.kimi.englishlessonapp.ui.theme.GradeGood
import com.kimi.englishlessonapp.ui.theme.GradeHard
import com.kimi.englishlessonapp.ui.theme.ReaderSection
import com.kimi.englishlessonapp.ui.theme.onSectionSurface
import com.kimi.englishlessonapp.ui.theme.onSpeakerSurface
import com.kimi.englishlessonapp.ui.theme.sectionSurface
import com.kimi.englishlessonapp.ui.theme.speakerSurface
import com.kimi.englishlessonapp.tts.SpeechClip
import com.kimi.englishlessonapp.tts.SpeechText
import com.kimi.englishlessonapp.tts.TtsStatus

/** Saves a blank's typed values (`List<String>`) across scroll-away and configuration change. */
private val ClozeValuesSaver = listSaver<List<String>, String>(
    save = { it },
    restore = { it },
)

/** Saves per-blank check results (`List<ClozeResult?>`, null = unanswered) across recreation. */
private val ClozeResultsSaver = listSaver<List<ClozeResult?>, String>(
    save = { results -> results.map { it?.name ?: "" } },
    restore = { saved -> saved.map { if (it.isEmpty()) null else ClozeResult.valueOf(it) } },
)

/** Saves an `order` item's tapped token indices across recreation. */
private val OrderSequenceSaver = listSaver<List<Int>, Int>(
    save = { it },
    restore = { it },
)

/**
 * The eight reader sections that unlock one at a time via Continue. Teacher notes and New words are
 * separate, always-visible items above this sequence, so they are not part of the disclosure list.
 */
private val progressSections = listOf(
    ReaderSection.WARM_UP,
    ReaderSection.STORY,
    ReaderSection.CIRCLE,
    ReaderSection.TALK,
    ReaderSection.GRAMMAR,
    ReaderSection.PRACTICE,
    ReaderSection.SPEAK,
    ReaderSection.CLOSE,
)

/**
 * Lesson reader with progressive disclosure. Phase 5 adds role-aware answer keys (practice/circle
 * keys and teacher notes are **Teacher-only**), a sticky **Mark done** bar, and accessible labels.
 * English audio: sentence-level play buttons, a 0.75× slow toggle, replay and dialogue shadowing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonReaderScreen(
    lesson: Lesson,
    packId: String,
    role: String,
    onBack: () -> Unit,
    onMarkDone: () -> Unit,
    modifier: Modifier = Modifier,
    done: Boolean = false,
) {
    val sections = progressSections
    var revealed by rememberSaveable(packId, lesson.lessonKey) { mutableIntStateOf(0) }
    var markedDone by rememberSaveable(packId, lesson.lessonKey) { mutableStateOf(done) }
    val lastIndex = sections.lastIndex
    val teacher = ReaderAccess.showsAnswerKeys(role)

    val audio = rememberReaderAudio()
    val prefs by audio.prefsRepository.preferences.collectAsStateWithLifecycle(initialValue = UserPreferences())
    val tts by audio.controller.state.collectAsStateWithLifecycle()
    val playEnabled = tts.status.canSpeak
    KeepScreenOn(prefs.keepScreenOn)
    val backDescription = stringResource(R.string.a11y_back_to_lessons)
    val markDoneDescription = stringResource(R.string.a11y_mark_lesson_done)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("${lesson.number}. ${lesson.title}") },
                navigationIcon = {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = backDescription },
                    ) { Text(stringResource(R.string.reader_back)) }
                },
            )
        },
        bottomBar = {
            if (revealed == lastIndex) {
                Surface(tonalElevation = 3.dp) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                                ),
                            )
                            .padding(12.dp),
                    ) {
                        if (markedDone) {
                            Text(
                                text = stringResource(R.string.reader_marked_done),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        } else {
                            Button(
                                onClick = {
                                    markedDone = true
                                    onMarkDone()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .semantics { contentDescription = markDoneDescription },
                            ) { Text(stringResource(R.string.reader_mark_done)) }
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Header(lesson)
                Spacer(Modifier.height(12.dp))
                TtsStatusNotice(tts.status)
                if (tts.status == TtsStatus.READY) {
                    SlowToggle(slow = tts.slow) { audio.controller.setSlow(it) }
                }
            }

            if (teacher) {
                item(key = "teacher_notes") {
                    ReaderCard(ReaderSection.TEACHER_NOTES) { TeacherNotesSection(lesson) }
                }
            }

            item(key = "new_words") {
                ReaderCard(ReaderSection.NEW_WORDS) { NewWordsSection(lesson, playEnabled, audio::play) }
            }

            sections.forEachIndexed { index, section ->
                if (index <= revealed) {
                    item(key = section.name) {
                        ReaderCard(section) {
                            SectionHeader(section)
                            when (section) {
                                // Teacher notes and New words are always-visible items above this
                                // disclosure loop, so they never reach this branch.
                                ReaderSection.TEACHER_NOTES, ReaderSection.NEW_WORDS -> Unit
                                ReaderSection.WARM_UP -> WarmUpSection(lesson, playEnabled, audio::play)
                                ReaderSection.STORY -> StorySection(lesson, playEnabled, audio::play)
                                ReaderSection.CIRCLE -> CircleSection(lesson, showAnswers = teacher)
                                ReaderSection.TALK -> TalkSection(lesson, playEnabled, audio::play)
                                ReaderSection.GRAMMAR -> GrammarSection(lesson, playEnabled, audio::play)
                                ReaderSection.PRACTICE -> PracticeSection(lesson, showAnswers = teacher)
                                ReaderSection.SPEAK -> SpeakSection(lesson, playEnabled, audio::play)
                                ReaderSection.CLOSE -> CloseSection(lesson)
                            }
                            if (index == revealed && index < lastIndex) {
                                Spacer(Modifier.height(16.dp))
                                Button(
                                    onClick = { revealed = (revealed + 1).coerceAtMost(lastIndex) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) { Text(stringResource(R.string.reader_continue)) }
                            }
                        }
                    }
                }
            }

            if (revealed == lastIndex) {
                item {
                    Text(
                        text = stringResource(R.string.reader_end_of_lesson),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

/** Role gate for teacher-only reader surfaces (answer keys, teacher notes). */
object ReaderAccess {
    fun canSeeTeacherContent(role: String): Boolean = role == UserPreferences.ROLE_TEACHER

    /** Practice and circle answer keys are shown only to a Teacher (SPEC "Onboarding & roles"). */
    fun showsAnswerKeys(role: String): Boolean = canSeeTeacherContent(role)
}

@Composable
private fun Header(lesson: Lesson) {
    Text(text = lesson.title, style = MaterialTheme.typography.headlineSmall)
    lesson.titleEn?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
    Text(
        text = buildString {
            append(lesson.level.token)
            append(" · block ").append(lesson.block)
            lesson.cefrBlock?.let { append(" · ").append(it) }
            lesson.timeMinutes?.let { append(" · ").append(it).append(" min") }
        },
        style = MaterialTheme.typography.labelMedium,
    )
}

@Composable
private fun SectionHeader(section: ReaderSection) {
    ReaderSectionHeader(
        title = when (section) {
            ReaderSection.TEACHER_NOTES -> stringResource(R.string.reader_teacher_notes)
            ReaderSection.NEW_WORDS -> stringResource(R.string.reader_section_words)
            ReaderSection.WARM_UP -> stringResource(R.string.reader_section_warmup)
            ReaderSection.STORY -> stringResource(R.string.reader_section_story)
            ReaderSection.CIRCLE -> stringResource(R.string.reader_section_circle)
            ReaderSection.TALK -> stringResource(R.string.reader_section_talk)
            ReaderSection.GRAMMAR -> stringResource(R.string.reader_section_grammar)
            ReaderSection.PRACTICE -> stringResource(R.string.reader_section_practice)
            ReaderSection.SPEAK -> stringResource(R.string.reader_section_speak)
            ReaderSection.CLOSE -> stringResource(R.string.reader_section_close)
        },
    )
}

/**
 * A section's container: a per-section pastel card (`SectionColors.kt`) so each reader section reads
 * in its own color instead of one grey slab. The English reading text inside sits on the pastel at its
 * matching `onSectionSurface` color (>= 4.5:1) — color lives in the card, never under the text.
 */
@Composable
private fun ReaderCard(section: ReaderSection, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = sectionSurface(section),
            contentColor = onSectionSurface(section),
        ),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

/** A section title with a primary accent dot, mirroring the lesson list's block headers. */
@Composable
private fun ReaderSectionHeader(title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(end = 8.dp)
                .size(10.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun TeacherNotesSection(lesson: Lesson) {
    val teacher = lesson.teacher
    ReaderSectionHeader(stringResource(R.string.reader_teacher_notes))
    Text(teacher.scene)
    if (teacher.doNot.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.reader_teacher_do_not), fontWeight = FontWeight.SemiBold)
        teacher.doNot.forEach { Text("• $it") }
    }
    if (teacher.pronunciation.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.reader_teacher_pronunciation), fontWeight = FontWeight.SemiBold)
        teacher.pronunciation.forEach { Text("• ${it.word} ≈ ${it.respelling}") }
    }
    if (teacher.errorNote.isNotBlank()) {
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.reader_teacher_error_note), fontWeight = FontWeight.SemiBold)
        Text(teacher.errorNote)
    }
    if (teacher.notes.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        teacher.notes.forEach { Text("• $it") }
    }
}

@Composable
private fun NewWordsSection(lesson: Lesson, playEnabled: Boolean, onPlay: (String) -> Unit) {
    ReaderSectionHeader(stringResource(R.string.reader_section_words))
    lesson.newWords.forEach { word ->
        val clip = SpeechText.newWord(word)
        NewWordChip(clip = clip, gloss = word.gloss, playEnabled = playEnabled, onPlay = onPlay)
    }
}

/**
 * A single new word as a `primaryContainer` chip: the English surface form, its Polish gloss, and a
 * prominent Play button. The chip is a colored container; its text stays on the chip's pale fill at
 * `onPrimaryContainer` contrast (>= 4.5:1).
 */
@Composable
private fun NewWordChip(
    clip: SpeechClip,
    gloss: String,
    playEnabled: Boolean,
    onPlay: (String) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(clip.audioText, fontWeight = FontWeight.SemiBold)
                Text(gloss, style = MaterialTheme.typography.bodySmall)
            }
            LanguagePlayButton(onClick = { onPlay(clip.audioText) }, enabled = playEnabled)
        }
    }
}

@Composable
private fun WarmUpSection(lesson: Lesson, playEnabled: Boolean, onPlay: (String) -> Unit) {
    lesson.warmUp.forEach { item ->
        Text("• ${item.pl}")
        item.gloss?.let { Text("  ($it)", style = MaterialTheme.typography.bodySmall) }
        item.cue?.let { Text("  ($it)", style = MaterialTheme.typography.bodySmall) }
        LanguagePlayButton(onClick = { onPlay(item.pl) }, enabled = playEnabled)
    }
}

@Composable
private fun StorySection(lesson: Lesson, playEnabled: Boolean, onPlay: (String) -> Unit) {
    lesson.story.sentences.forEach { sentence ->
        val clip = SpeechText.storySentence(sentence)
        TargetLine(clip = clip, gloss = sentence.en, playEnabled = playEnabled, onPlay = onPlay)
    }
    lesson.gloss?.let {
        Spacer(Modifier.height(8.dp))
        Text(it, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun CircleSection(lesson: Lesson, showAnswers: Boolean) {
    lesson.circle.forEach { item ->
        if (showAnswers) {
            AnswerKey {
                val yesNo = stringResource(
                    if (item.answer) R.string.reader_answer_yes else R.string.reader_answer_no,
                )
                Text(stringResource(R.string.reader_answer_key_line, item.pl, yesNo))
            }
        } else {
            Text(item.pl)
            item.gloss?.let { Text("($it)", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun TalkSection(lesson: Lesson, playEnabled: Boolean, onPlay: (String) -> Unit) {
    Text(stringResource(R.string.reader_shadow_hint), style = MaterialTheme.typography.bodySmall)
    lesson.talk.forEach { line ->
        val speaker = line.speaker
        val clip = SpeechText.talkLine(line)
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            shape = MaterialTheme.shapes.small,
            color = speakerSurface(line.speaker),
            contentColor = onSpeakerSurface(line.speaker),
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = "$speaker: ",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = line.pl,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                }
                line.en?.let { Text("($it)", style = MaterialTheme.typography.bodySmall) }
                ShadowingControls(clip = clip, enabled = playEnabled, onPlay = onPlay)
            }
        }
    }
}

@Composable
private fun GrammarSection(lesson: Lesson, playEnabled: Boolean, onPlay: (String) -> Unit) {
    Text(stringResource(R.string.reader_grammar_meaning), fontWeight = FontWeight.SemiBold)
    Text(lesson.grammar.meaning)
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.reader_grammar_form), fontWeight = FontWeight.SemiBold)
    lesson.grammar.form.forEach { Text("• $it") }
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.reader_grammar_en_to_pl), fontWeight = FontWeight.SemiBold)
    Text(lesson.grammar.enToPl)
    Spacer(Modifier.height(8.dp))
    lesson.grammar.examples.forEach { example ->
        val clip = SpeechText.grammarExample(example)
        TargetLine(clip = clip, gloss = example.gloss, playEnabled = playEnabled, onPlay = onPlay)
    }
}

@Composable
private fun PracticeSection(lesson: Lesson, showAnswers: Boolean) {
    lesson.practice.forEachIndexed { index, item ->
        if (item.type == PracticeType.GAP && !showAnswers && Cloze.hasBlank(item.prompt)) {
            GapPracticeRow(index + 1, item)
        } else if (item.type == PracticeType.ORDER && !showAnswers && !item.options.isNullOrEmpty()) {
            OrderPracticeRow(index + 1, item)
        } else if (
            item.type == PracticeType.CHOOSE && !showAnswers && !item.options.isNullOrEmpty() &&
            chooseCorrectIndex(item) >= 0
        ) {
            ChoosePracticeRow(index + 1, item)
        } else {
            PracticeRow(index + 1, item, showAnswers)
        }
    }
}

@Composable
private fun PracticeRow(number: Int, item: PracticeItem, showAnswers: Boolean) {
    Text("$number. ${item.prompt}")
    item.options?.let { Text("  ${it.joinToString(" / ")}", style = MaterialTheme.typography.bodySmall) }
    if (showAnswers && !item.open && item.answer != null) {
        AnswerKey { Text(item.answer) }
    }
}

/**
 * A Learner-facing `gap` practice item: each `___` blank is a tappable inline field; the per-item
 * Check button (or the IME Done action on the last blank) evaluates every blank and reveals
 * correct/close/incorrect feedback. The answer key is never shown before the Learner submits.
 */
@Composable
private fun GapPracticeRow(number: Int, item: PracticeItem) {
    val blankCount = Cloze.blankCount(item.prompt)
    val answers = Cloze.perBlankAnswers(item.answer.orEmpty(), blankCount)
    var values by rememberSaveable(item, stateSaver = ClozeValuesSaver) {
        mutableStateOf(List(blankCount) { "" })
    }
    var results by rememberSaveable(item, stateSaver = ClozeResultsSaver) {
        mutableStateOf(List(blankCount) { null as ClozeResult? })
    }

    val check = {
        results = (0 until blankCount).map { i ->
            val typed = values.getOrNull(i).orEmpty()
            if (typed.isBlank()) null else Cloze.check(typed, answers.getOrNull(i).orEmpty())
        }
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = "$number.",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(end = 6.dp),
            )
            BlankedText(
                prompt = item.prompt,
                values = values,
                results = results,
                answers = answers,
                tagPrefix = "gap-$number",
                onValueChange = { i, v ->
                    values = values.toMutableList().also { it[i] = v }
                    results = List(blankCount) { null }
                },
                onDone = check,
                modifier = Modifier.weight(1f),
            )
        }
        item.options?.let { Text("  ${it.joinToString(" / ")}", style = MaterialTheme.typography.bodySmall) }
        ClozeFeedback(results = results, answers = answers, multi = blankCount > 1)
        Button(
            onClick = check,
            enabled = values.any { it.isNotBlank() },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .heightIn(min = 48.dp)
                .testTag("gap-$number-check"),
        ) { Text(stringResource(R.string.practice_check)) }
    }
}

/**
 * A Learner-facing `order` practice item: the authored `options[]` are shown as tappable tokens in
 * canonical order; tapping a token appends it (numbered) to the learner's sequence, tapping a placed
 * token removes it and renumbers the rest. **Check** compares the tapped sequence against the
 * canonical order (SPEC "Interactive practice").
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrderPracticeRow(number: Int, item: PracticeItem) {
    val options = item.options.orEmpty()
    var sequence by rememberSaveable(item, stateSaver = OrderSequenceSaver) {
        mutableStateOf(emptyList<Int>())
    }
    var checked by rememberSaveable(item) { mutableStateOf(false) }
    var correct by rememberSaveable(item) { mutableStateOf(false) }

    val check = {
        checked = true
        correct = sequence == (0 until options.size).toList()
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text("$number. ${item.prompt}")
        FlowRow(
            modifier = Modifier.padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEachIndexed { index, token ->
                val position = sequence.indexOf(index)
                val label = if (position >= 0) "${position + 1}. $token" else token
                val state = if (position >= 0) {
                    stringResource(R.string.practice_order_token_placed, position + 1)
                } else {
                    stringResource(R.string.practice_order_token_unplaced)
                }
                OutlinedButton(
                    onClick = {
                        checked = false
                        sequence = if (position >= 0) sequence - index else sequence + index
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics { stateDescription = state }
                        .testTag("order-$number-token-$index"),
                ) { Text(label) }
            }
        }
        if (checked) {
            if (correct) {
                FeedbackBadge("\u2713", GradeGood, stringResource(R.string.practice_correct))
            } else {
                FeedbackBadge(
                    "\u2717",
                    GradeAgain,
                    stringResource(R.string.practice_order_wrong, item.answer.orEmpty()),
                )
            }
        }
        Button(
            onClick = check,
            enabled = sequence.size == options.size,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .heightIn(min = 48.dp)
                .testTag("order-$number-check"),
        ) { Text(stringResource(R.string.practice_check)) }
    }
}

/** Index of the option that matches a `choose` item's authored `answer`, or -1 when none does. */
private fun chooseCorrectIndex(item: PracticeItem): Int {
    val answer = item.answer ?: return -1
    return item.options.orEmpty().indexOfFirst { Cloze.check(it, answer) == ClozeResult.CORRECT }
}

/**
 * A Learner-facing `choose` practice item: the authored `options[]` render as a single-choice radio
 * list; **Check** marks the pick, highlighting the correct option green and a wrong pick red and
 * revealing the authored `answer` only after submit (SPEC "Interactive practice").
 */
@Composable
private fun ChoosePracticeRow(number: Int, item: PracticeItem) {
    val options = item.options.orEmpty()
    val answer = item.answer.orEmpty()
    val correctIndex = chooseCorrectIndex(item)
    var selected by rememberSaveable(item) { mutableIntStateOf(-1) }
    var checked by rememberSaveable(item) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text("$number. ${stringResource(R.string.practice_choose_prompt)}")
        options.forEachIndexed { index, option ->
            val chosen = selected == index
            val isCorrect = checked && index == correctIndex
            val isWrongPick = checked && chosen && index != correctIndex
            val container = when {
                isCorrect -> GradeGood.copy(alpha = 0.15f)
                isWrongPick -> GradeAgain.copy(alpha = 0.15f)
                chosen -> MaterialTheme.colorScheme.primaryContainer
                else -> MaterialTheme.colorScheme.surface
            }
            val content = when {
                isCorrect -> GradeGood
                isWrongPick -> GradeAgain
                chosen -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurface
            }
            val border = when {
                isCorrect -> BorderStroke(2.dp, GradeGood)
                isWrongPick -> BorderStroke(2.dp, GradeAgain)
                chosen -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .selectable(
                        selected = chosen,
                        role = Role.RadioButton,
                        onClick = {
                            selected = index
                            checked = false
                        },
                    )
                    .testTag("choose-$number-option-$index"),
                shape = MaterialTheme.shapes.small,
                color = container,
                border = border,
            ) {
                Row(
                    modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = chosen, onClick = null, modifier = Modifier.clearAndSetSemantics { })
                    Spacer(Modifier.width(8.dp))
                    Text(option, color = content, modifier = Modifier.padding(vertical = 8.dp))
                }
            }
        }
        if (checked) {
            if (selected == correctIndex) {
                FeedbackBadge("\u2713", GradeGood, stringResource(R.string.practice_correct))
            } else {
                FeedbackBadge("\u2717", GradeAgain, stringResource(R.string.practice_wrong_one, answer))
            }
        }
        Button(
            onClick = { checked = true },
            enabled = selected >= 0,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .heightIn(min = 48.dp)
                .testTag("choose-$number-check"),
        ) { Text(stringResource(R.string.practice_check)) }
    }
}

/** Renders [prompt] inline, replacing each `___` with a tappable [BlankField]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlankedText(
    prompt: String,
    values: List<String>,
    results: List<ClozeResult?>,
    answers: List<String>,
    tagPrefix: String,
    onValueChange: (Int, String) -> Unit,
    onDone: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val segments = Cloze.segments(prompt)
    val blankCount = (segments.size - 1).coerceAtLeast(0)
    val focusRequesters = remember { List(blankCount) { FocusRequester() } }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        segments.forEachIndexed { index, segment ->
            val trimmed = segment.trim()
            if (trimmed.isNotEmpty()) {
                Text(trimmed, style = MaterialTheme.typography.bodyLarge)
            }
            if (index < segments.size - 1) {
                val base = stringResource(R.string.practice_blank_label, index + 1, blankCount)
                val expected = answers.getOrNull(index).orEmpty()
                val stateDescription = when (results.getOrNull(index)) {
                    ClozeResult.CORRECT -> stringResource(R.string.practice_blank_state_correct)
                    ClozeResult.CLOSE -> stringResource(R.string.practice_blank_state_close, expected)
                    ClozeResult.INCORRECT -> stringResource(R.string.practice_blank_state_wrong, expected)
                    null -> null
                }
                val isLast = index == blankCount - 1
                val imeAction = when {
                    onDone == null -> ImeAction.Default
                    isLast -> ImeAction.Done
                    else -> ImeAction.Next
                }
                val onImeAction: (() -> Unit)? = when {
                    onDone == null -> null
                    isLast -> onDone
                    else -> ({ focusRequesters[index + 1].requestFocus() })
                }
                BlankField(
                    value = values.getOrNull(index).orEmpty(),
                    result = results.getOrNull(index),
                    onValueChange = { onValueChange(index, it) },
                    imeAction = imeAction,
                    onImeAction = onImeAction,
                    focusRequester = focusRequesters[index],
                    description = base,
                    stateDescription = stateDescription,
                    tag = "$tagPrefix-$index",
                )
            }
        }
    }
}

/** A single underlined inline text field (>= 48dp) whose underline reflects its check state. */
@Composable
private fun BlankField(
    value: String,
    result: ClozeResult?,
    onValueChange: (String) -> Unit,
    imeAction: ImeAction,
    onImeAction: (() -> Unit)?,
    focusRequester: FocusRequester,
    description: String,
    stateDescription: String?,
    tag: String,
) {
    val underline = when (result) {
        ClozeResult.CORRECT -> GradeGood
        ClozeResult.CLOSE -> GradeHard
        ClozeResult.INCORRECT -> GradeAgain
        null -> MaterialTheme.colorScheme.primary
    }
    val textColor = when (result) {
        ClozeResult.CLOSE -> GradeHard
        ClozeResult.INCORRECT -> GradeAgain
        else -> MaterialTheme.colorScheme.onSurface
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Text,
            imeAction = imeAction,
        ),
        keyboardActions = when (imeAction) {
            ImeAction.Next -> KeyboardActions(onNext = { onImeAction?.invoke() })
            ImeAction.Done -> KeyboardActions(onDone = { onImeAction?.invoke() })
            else -> KeyboardActions.Default
        },
        decorationBox = { inner ->
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .padding(top = 10.dp, bottom = 6.dp)
                    .drawBehind {
                        val y = size.height - 2.dp.toPx()
                        drawLine(underline, Offset(0f, y), Offset(size.width, y), strokeWidth = 2.dp.toPx())
                    },
                contentAlignment = Alignment.BottomStart,
            ) { inner() }
        },
        modifier = Modifier
            .widthIn(min = 88.dp)
            .focusRequester(focusRequester)
            .semantics {
                contentDescription = description
                if (stateDescription != null) this.stateDescription = stateDescription
            }
            .testTag(tag),
    )
}

/** Post-check feedback: color + glyph + text, per blank (correct/close/incorrect). */
@Composable
private fun ClozeFeedback(results: List<ClozeResult?>, answers: List<String>, multi: Boolean) {
    if (results.all { it == null }) return
    if (results.all { it == ClozeResult.CORRECT }) {
        FeedbackBadge("\u2713", GradeGood, stringResource(R.string.practice_correct))
        return
    }
    results.forEachIndexed { index, result ->
        val expected = answers.getOrNull(index).orEmpty()
        when (result) {
            ClozeResult.CLOSE -> FeedbackBadge(
                "\u2248",
                GradeHard,
                if (multi) stringResource(R.string.practice_close_multi, index + 1, expected)
                else stringResource(R.string.practice_close_one, expected),
            )
            ClozeResult.INCORRECT -> FeedbackBadge(
                "\u2717",
                GradeAgain,
                if (multi) stringResource(R.string.practice_wrong_multi, index + 1, expected)
                else stringResource(R.string.practice_wrong_one, expected),
            )
            null, ClozeResult.CORRECT -> Unit
        }
    }
}

@Composable
private fun FeedbackBadge(glyph: String, color: Color, text: String) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = text },
        color = color,
        contentColor = Color.White,
        shape = MaterialTheme.shapes.small,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(glyph, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun AnswerKey(content: @Composable () -> Unit) {
    val answerKeyDescription = stringResource(R.string.a11y_answer_key)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = answerKeyDescription },
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.small,
    ) {
        Column(Modifier.padding(8.dp)) {
            Text(
                text = stringResource(R.string.reader_teacher_answers),
                style = MaterialTheme.typography.labelSmall,
            )
            content()
        }
    }
}

@Composable
private fun SpeakSection(lesson: Lesson, playEnabled: Boolean, onPlay: (String) -> Unit) {
    lesson.speak.forEachIndexed { index, item ->
        if (item.model != null && Cloze.hasBlank(item.text)) {
            CheckedSpeakLine(item, index, playEnabled, onPlay)
        } else {
            FreeSpeakLine(item, index, playEnabled, onPlay)
        }
    }
}

/**
 * A Speak prompt with no answer key (`model == null`) or without blanks: rendered as its `text` for
 * the learner to say aloud. Any `___` stays a visual cue and the parenthetical is a suggestion, not
 * an answer — there is nothing to type or check. Play is shown only when a `model` exists, since the
 * raw `text` (blanks + English cues) is not an English sentence to synthesize.
 */
@Composable
private fun FreeSpeakLine(item: SpeakLine, index: Int, playEnabled: Boolean, onPlay: (String) -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        Text("• ", style = MaterialTheme.typography.bodyLarge)
        Column(Modifier.weight(1f)) {
            Text(item.text, style = MaterialTheme.typography.bodyLarge)
            item.gloss?.let { Text("($it)", style = MaterialTheme.typography.bodySmall) }
        }
        item.model?.let { model ->
            LanguagePlayButton(
                onClick = { onPlay(model) },
                enabled = playEnabled,
                modifier = Modifier.testTag("speak-$index-play"),
            )
        }
    }
}

/**
 * A Speak prompt carrying a non-null `model`: its `___` blanks are typeable and the per-item Check
 * scores the learner's reconstructed sentence against the model (SPEC "Interactive practice"). The
 * model is also what Play speaks, since `text` carries blanks.
 */
@Composable
private fun CheckedSpeakLine(item: SpeakLine, index: Int, playEnabled: Boolean, onPlay: (String) -> Unit) {
    val model = item.model.orEmpty()
    val blankCount = Cloze.blankCount(item.text)
    var values by rememberSaveable(item, stateSaver = ClozeValuesSaver) {
        mutableStateOf(List(blankCount) { "" })
    }
    var result by rememberSaveable(item) { mutableStateOf<ClozeResult?>(null) }
    val check = {
        val segments = Cloze.segments(item.text)
        val typed = buildString {
            segments.forEachIndexed { i, segment ->
                append(segment)
                values.getOrNull(i)?.let { append(it) }
            }
        }
        result = Cloze.checkSentence(typed, model)
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text("• ", style = MaterialTheme.typography.bodyLarge)
            BlankedText(
                prompt = item.text,
                values = values,
                results = List(blankCount) { null },
                answers = List(blankCount) { "" },
                tagPrefix = "speak-$index",
                onValueChange = { i, v ->
                    values = values.toMutableList().also { it[i] = v }
                    result = null
                },
                onDone = check,
                modifier = Modifier.weight(1f),
            )
        }
        item.gloss?.let { Text("($it)", style = MaterialTheme.typography.bodySmall) }
        when (result) {
            ClozeResult.CORRECT ->
                FeedbackBadge("\u2713", GradeGood, stringResource(R.string.practice_correct))
            ClozeResult.CLOSE ->
                FeedbackBadge("\u2248", GradeHard, stringResource(R.string.practice_close_one, model))
            ClozeResult.INCORRECT ->
                FeedbackBadge("\u2717", GradeAgain, stringResource(R.string.practice_wrong_one, model))
            null -> Unit
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { check() },
                enabled = values.all { it.isNotBlank() },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("speak-$index-check"),
            ) { Text(stringResource(R.string.practice_check)) }
            if (result != null) {
                LanguagePlayButton(
                    onClick = { onPlay(model) },
                    enabled = playEnabled,
                    modifier = Modifier.testTag("speak-$index-play"),
                )
            }
        }
    }
}

@Composable
private fun CloseSection(lesson: Lesson) {
    Text(lesson.close.ruleEn)
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.reader_homework), fontWeight = FontWeight.SemiBold)
    Text(lesson.close.homework)
}

/**
 * An English line with its play button and optional Polish gloss. Only [SpeechClip.audioText]
 * is ever sent to TTS; the gloss is display-only.
 */
@Composable
private fun TargetLine(
    clip: SpeechClip,
    gloss: String?,
    playEnabled: Boolean,
    onPlay: (String) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(clip.audioText)
            gloss?.let { Text("($it)", style = MaterialTheme.typography.bodySmall) }
        }
        LanguagePlayButton(onClick = { onPlay(clip.audioText) }, enabled = playEnabled)
    }
}
