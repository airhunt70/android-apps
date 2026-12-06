package com.kimi.englishlessonapp.ui.reader

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.lesson.Lesson
import com.kimi.englishlessonapp.lesson.LessonParser
import com.kimi.englishlessonapp.lesson.PracticeItem
import com.kimi.englishlessonapp.lesson.PracticeType
import com.kimi.englishlessonapp.prefs.UserPreferences
import com.kimi.englishlessonapp.support.LessonFixture
import com.kimi.englishlessonapp.ui.ReaderHost
import com.kimi.englishlessonapp.ui.theme.EnglishLessonAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Closing the reader (Back) and reopening the same lesson must not lose the learner's place: the
 * section reveal and practice answers are held by the [ReaderHost] state holder. This mirrors the
 * real [com.kimi.englishlessonapp.ui.LessonApp] wiring, where the holder lives above the reader.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(qualifiers = "w400dp-h3200dp")
class ReaderStateRetentionTest {

    @get:Rule
    val compose = createComposeRule()

    private val lessonA = lesson("lsn1", "sera")
    private val lessonB = lesson("lsn2", "masła")

    private fun lesson(key: String, answer: String): Lesson =
        LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            lessonKey = key,
            practice = listOf(
                PracticeItem(PracticeType.GAP, "Chciałabym kilo ___ (ser).", null, answer, false),
            ),
        )

    /** Renders the reader under one holder, switching between lesson A, lesson B and closed. */
    private fun renderReader(visible: MutableState<String?> = mutableStateOf("A")) {
        compose.setContent {
            EnglishLessonAppTheme {
                val holder = rememberSaveableStateHolder()
                when (visible.value) {
                    "A" -> ReaderHost(
                        lesson = lessonA,
                        packId = "core",
                        lessonKey = "lsn1",
                        role = UserPreferences.ROLE_LEARNER,
                        onBack = {},
                        onMarkDone = {},
                        stateHolder = holder,
                    )
                    "B" -> ReaderHost(
                        lesson = lessonB,
                        packId = "core",
                        lessonKey = "lsn2",
                        role = UserPreferences.ROLE_LEARNER,
                        onBack = {},
                        onMarkDone = {},
                        stateHolder = holder,
                    )
                    else -> Unit
                }
            }
        }
    }

    private fun show(visible: MutableState<String?>, value: String?) {
        compose.runOnIdle { visible.value = value }
        compose.waitForIdle()
    }

    private fun advanceToPractice() {
        repeat(5) { compose.onNodeWithText("Dalej").performClick() }
    }

    private fun typeAndCheckTheGap(typed: String, expected: String) {
        compose.onNodeWithTag("gap-1-0").performTextInput(typed)
        compose.onNodeWithTag("gap-1-check").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Odpowiedź to $expected").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun answerTheGap(typed: String, expected: String) {
        advanceToPractice()
        typeAndCheckTheGap(typed, expected)
    }

    @Test
    fun revealAndPracticeAnswersSurviveClosingAndReopeningTheLesson() {
        val visible = mutableStateOf<String?>("A")
        renderReader(visible)
        answerTheGap("ser", "sera")

        show(visible, null)
        show(visible, "A")

        compose.onNodeWithTag("gap-1-0").assertTextEquals("ser")
        compose.onNodeWithText("Odpowiedź to sera").assertExists()
    }

    @Test
    fun eachLessonKeepsItsOwnReaderState() {
        val visible = mutableStateOf<String?>("A")
        renderReader(visible)
        answerTheGap("ser", "sera")

        // A different lesson under the same holder starts fresh …
        show(visible, "B")
        advanceToPractice()
        compose.onNodeWithTag("gap-1-0").assertTextEquals("")
        typeAndCheckTheGap("chleb", "masła")

        // … and switching back restores each lesson's own answers independently.
        show(visible, "A")
        compose.onNodeWithTag("gap-1-0").assertTextEquals("ser")
        show(visible, "B")
        compose.onNodeWithTag("gap-1-0").assertTextEquals("chleb")
    }

    @Test
    fun readerStateSurvivesProcessDeathRestore() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            EnglishLessonAppTheme {
                val holder = rememberSaveableStateHolder()
                ReaderHost(
                    lesson = lessonA,
                    packId = "core",
                    lessonKey = "lsn1",
                    role = UserPreferences.ROLE_LEARNER,
                    onBack = {},
                    onMarkDone = {},
                    stateHolder = holder,
                )
            }
        }
        answerTheGap("ser", "sera")

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithTag("gap-1-0").assertTextEquals("ser")
        compose.onNodeWithText("Odpowiedź to sera").assertExists()
    }
}
