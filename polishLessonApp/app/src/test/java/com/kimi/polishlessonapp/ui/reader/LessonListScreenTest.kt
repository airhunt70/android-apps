package com.kimi.polishlessonapp.ui.reader

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.polishlessonapp.data.local.content.LessonEntity
import com.kimi.polishlessonapp.srs.HomeStats
import com.kimi.polishlessonapp.ui.theme.PolishLessonAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home dashboard rendered for real: lesson rows, continue card and the stat surfaces must carry the
 * resource-backed [com.kimi.polishlessonapp.ui.A11y] labels TalkBack reads. A tall qualifier keeps
 * the lazy list's rows composed and clickable (Robolectric's default viewport is tiny).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(qualifiers = "w400dp-h1600dp")
class LessonListScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val lesson = LessonEntity(
        packId = "core",
        lessonKey = "lsn1",
        number = 3,
        title = "Poproszę kilo sera",
        level = "A1",
        block = 3,
        cefrBlock = null,
        timeMinutes = 15,
        grammarJobId = "g",
        ordinal = 0,
    )

    private val stats = HomeStats(
        dueToday = 7,
        wordsKnown = 12,
        questDaysStudied = 3,
        questTargetDays = 5,
        questWindowDays = 7,
        streakDays = 4,
        minutesStudied = 42,
    )

    @Test
    fun lessonRowsAndContinueCardExposeTheirSpokenLabelsAndOpenTheLesson() {
        var opened: LessonEntity? = null
        compose.setContent {
            PolishLessonAppTheme {
                LessonListScreen(
                    lessons = listOf(lesson),
                    packTitles = mapOf("core" to "Core"),
                    onOpen = { opened = it },
                    stats = stats,
                    continueLesson = lesson,
                    onContinue = { opened = it },
                )
            }
        }

        compose.onNodeWithContentDescription("Lesson 3, Poproszę kilo sera, level A1")
            .assertExists()
            .performClick()
        compose.waitUntil(5_000) { opened == lesson }

        opened = null
        compose.onNodeWithContentDescription("Continue lesson Poproszę kilo sera")
            .assertExists()
            .performClick()
        compose.waitUntil(5_000) { opened == lesson }
    }

    @Test
    fun theHomeStatsSurfacesCarryTheirSpokenLabels() {
        compose.setContent {
            PolishLessonAppTheme {
                LessonListScreen(
                    lessons = listOf(lesson),
                    packTitles = mapOf("core" to "Core"),
                    onOpen = {},
                    stats = stats,
                )
            }
        }

        compose.onNodeWithContentDescription("7 cards due today").assertExists()
        compose.onNodeWithContentDescription("Words known: 12").assertExists()
        compose.onNodeWithContentDescription("Weekly quest: 3/7").assertExists()
        compose.onNodeWithContentDescription("Minutes studied: 42").assertExists()
        compose.onNodeWithContentDescription("Weekly quest: studied 3 of 7 days, target 5").assertExists()
        compose.onNodeWithContentDescription("4 day streak — nice pace").assertExists()
    }

    @Test
    fun aDoneLessonShowsACompletionTick() {
        compose.setContent {
            PolishLessonAppTheme {
                LessonListScreen(
                    lessons = listOf(lesson),
                    packTitles = mapOf("core" to "Core"),
                    onOpen = {},
                    doneKeys = setOf("core/lsn1"),
                )
            }
        }

        compose.onNodeWithContentDescription("Lesson 3, Poproszę kilo sera, level A1, done")
            .assertExists()
        compose.onNodeWithText("\u2713").assertExists()
    }
}
