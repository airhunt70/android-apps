package com.kimi.englishlessonapp.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.kimi.englishlessonapp.R
import com.kimi.englishlessonapp.data.local.content.LessonEntity
import com.kimi.englishlessonapp.data.local.overlay.lessonProgressKey
import com.kimi.englishlessonapp.srs.HomeStats
import com.kimi.englishlessonapp.srs.SrsConstants
import com.kimi.englishlessonapp.ui.A11y
import com.kimi.englishlessonapp.ui.theme.GradeGood
import com.kimi.englishlessonapp.ui.theme.blockAccent
import com.kimi.englishlessonapp.ui.theme.blockSurface
import com.kimi.englishlessonapp.ui.theme.onBlockSurface

/**
 * Home dashboard: due-today hero, stat tiles ("words known", weekly quest, minutes studied), a
 * forgiving 5/7 quest and gentle streak, a **Continue** card for the in-progress lesson, then the
 * installed lessons grouped **pack → block**. Nothing here is XP or competitive.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LessonListScreen(
    lessons: List<LessonEntity>,
    packTitles: Map<String, String>,
    onOpen: (LessonEntity) -> Unit,
    modifier: Modifier = Modifier,
    stats: HomeStats? = null,
    continueLesson: LessonEntity? = null,
    onContinue: (LessonEntity) -> Unit = {},
    doneKeys: Set<String> = emptySet(),
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.home_title))
                        Text(
                            text = stringResource(R.string.home_subtitle),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            stats?.let { item(key = "hero") { HomeHero(it) } }

            continueLesson?.let { lesson ->
                item(key = "continue") { ContinueCard(lesson = lesson, onClick = { onContinue(lesson) }) }
            }

            if (lessons.isEmpty()) {
                item(key = "empty") {
                    Column(Modifier.padding(12.dp)) {
                        Text(stringResource(R.string.home_empty), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.home_empty_body), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            lessons.groupBy { it.packId }.forEach { (packId, packLessons) ->
                item(key = "pack:$packId") {
                    SectionHeader(
                        text = packTitles[packId] ?: packId,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                packLessons.groupBy { it.block }.toSortedMap().forEach { (block, blockLessons) ->
                    item(key = "block:$packId:$block") {
                        SectionHeader(
                            text = stringResource(R.string.home_block, block),
                            style = MaterialTheme.typography.labelLarge,
                            accent = blockAccent(block),
                        )
                    }
                    items(blockLessons, key = { "${it.packId}/${it.lessonKey}" }) { lesson ->
                        LessonRow(
                            lesson = lesson,
                            done = lessonProgressKey(lesson.packId, lesson.lessonKey) in doneKeys,
                            onClick = { onOpen(lesson) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHero(stats: HomeStats) {
    val resources = LocalResources.current
    val dueDescription = A11y.dueHero(resources, stats.dueToday)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.home_due_today), style = MaterialTheme.typography.labelLarge)
            Text(
                text = if (stats.dueToday == 0) {
                    stringResource(R.string.home_due_today_none)
                } else {
                    stats.dueToday.toString()
                },
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { contentDescription = dueDescription },
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                StatTile(stringResource(R.string.home_words_known), stats.wordsKnown.toString())
                StatTile(
                    label = stringResource(R.string.home_quest_tile),
                    value = "${stats.questDaysStudied}/${stats.questWindowDays}",
                )
                StatTile(stringResource(R.string.home_minutes_studied), stats.minutesStudied.toString())
            }
            QuestDots(studied = stats.questDaysStudied, window = stats.questWindowDays)
            Text(
                text = stringResource(R.string.home_quest_positive, stats.questDaysStudied, stats.questWindowDays),
                style = MaterialTheme.typography.labelSmall,
            )
            Text(
                text = if (stats.streakDays == 0) {
                    stringResource(R.string.home_streak_none)
                } else {
                    stringResource(R.string.home_streak_days, stats.streakDays)
                },
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .semantics { contentDescription = A11y.streak(resources, stats.streakDays) },
            )
        }
    }
}

@Composable
private fun QuestDots(studied: Int, window: Int) {
    val resources = LocalResources.current
    val description = A11y.quest(resources, studied, SrsConstants.WEEKLY_QUEST_TARGET_DAYS, window)
    Row(
        modifier = Modifier
            .padding(top = 12.dp)
            .semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(window) { index ->
            val done = index < studied
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .background(
                        color = if (done) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = CircleShape,
                    )
                    ,
            )
        }
    }
}

@Composable
private fun StatTile(label: String, value: String) {
    val resources = LocalResources.current
    val description = A11y.statTile(resources, label, value)
    Column(Modifier.semantics(mergeDescendants = true) { contentDescription = description }) {
        Text(text = value, style = MaterialTheme.typography.titleLarge)
        Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ContinueCard(lesson: LessonEntity, onClick: () -> Unit) {
    val resources = LocalResources.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = A11y.continueCard(resources, lesson.title) },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.home_continue), style = MaterialTheme.typography.labelLarge)
            Text(
                text = "${lesson.number}. ${lesson.title}",
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String, style: TextStyle, accent: Color? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, bottom = 4.dp),
    ) {
        if (accent != null) {
            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(8.dp)
                    .background(accent, CircleShape),
            )
        }
        Text(text = text, style = style)
    }
}

@Composable
private fun LessonRow(lesson: LessonEntity, done: Boolean, onClick: () -> Unit) {
    val resources = LocalResources.current
    val accent = blockAccent(lesson.block)
    val surface = blockSurface(lesson.block)
    val onSurface = onBlockSurface(lesson.block)
    val description = if (done) {
        A11y.lessonRowDone(resources, lesson.number, lesson.title, lesson.level)
    } else {
        A11y.lessonRow(resources, lesson.number, lesson.title, lesson.level)
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description },
        colors = CardDefaults.cardColors(
            containerColor = surface,
            contentColor = onSurface,
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(accent),
            )
            Row(
                modifier = Modifier.weight(1f).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${lesson.number}. ${lesson.title}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(text = lesson.level, style = MaterialTheme.typography.labelMedium)
                }
                if (done) {
                    DoneTick()
                }
            }
        }
    }
}

/** Green completion badge shown on a done lesson row. */
@Composable
private fun DoneTick() {
    Box(
        modifier = Modifier.size(24.dp).background(GradeGood, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text("\u2713", color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}
