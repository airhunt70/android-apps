package com.kimi.englishlessonapp.ui.reader

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.data.local.content.LessonEntity
import com.kimi.englishlessonapp.srs.HomeStats
import com.kimi.englishlessonapp.ui.theme.EnglishLessonAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Home dashboard rendered for real: lesson rows, continue card and the stat surfaces must carry the
 * resource-backed [com.kimi.englishlessonapp.ui.A11y] labels TalkBack reads. A tall qualifier keeps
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
            EnglishLessonAppTheme {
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

        compose.onNodeWithContentDescription("Lekcja 3, Poproszę kilo sera, poziom A1")
            .assertExists()
            .performClick()
        compose.waitUntil(5_000) { opened == lesson }

        opened = null
        compose.onNodeWithContentDescription("Kontynuuj lekcję Poproszę kilo sera")
            .assertExists()
            .performClick()
        compose.waitUntil(5_000) { opened == lesson }
    }

    @Test
    fun theHomeStatsSurfacesCarryTheirSpokenLabels() {
        compose.setContent {
            EnglishLessonAppTheme {
                LessonListScreen(
                    lessons = listOf(lesson),
                    packTitles = mapOf("core" to "Core"),
                    onOpen = {},
                    stats = stats,
                )
            }
        }

        compose.onNodeWithContentDescription("Fiszki do powtórki dziś: 7").assertExists()
        compose.onNodeWithContentDescription("Znane słowa: 12").assertExists()
        compose.onNodeWithContentDescription("Cel tygodnia: 3/7").assertExists()
        compose.onNodeWithContentDescription("Minuty nauki: 42").assertExists()
        compose.onNodeWithContentDescription("Cel tygodnia: nauka przez 3 z 7 dni, cel 5").assertExists()
        compose.onNodeWithContentDescription("Seria 4 dni — dobre tempo").assertExists()
    }

    @Test
    fun aDoneLessonShowsACompletionTick() {
        compose.setContent {
            EnglishLessonAppTheme {
                LessonListScreen(
                    lessons = listOf(lesson),
                    packTitles = mapOf("core" to "Core"),
                    onOpen = {},
                    doneKeys = setOf("core/lsn1"),
                )
            }
        }

        compose.onNodeWithContentDescription("Lekcja 3, Poproszę kilo sera, poziom A1, zrobiona")
            .assertExists()
        compose.onNodeWithText("\u2713").assertExists()
    }
}
