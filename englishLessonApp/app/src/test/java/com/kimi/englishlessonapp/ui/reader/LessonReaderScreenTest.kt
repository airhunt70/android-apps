package com.kimi.englishlessonapp.ui.reader

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.lesson.LessonParser
import com.kimi.englishlessonapp.prefs.UserPreferences
import com.kimi.englishlessonapp.support.LessonFixture
import com.kimi.englishlessonapp.ui.theme.EnglishLessonAppTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Real-Compose role gating in the reader: teacher notes and the practice/circle answer keys are
 * hidden for a Learner and shown for a Teacher. A tall device qualifier reveals every progress
 * section at once so the disclosure steps are deterministic.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(qualifiers = "w400dp-h3200dp")
class LessonReaderScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val lesson = LessonParser.parse(LessonFixture.json("lsn1", 1))

    private fun render(role: String) {
        compose.setContent {
            EnglishLessonAppTheme {
                LessonReaderScreen(lesson = lesson, packId = "core", role = role, onBack = {}, onMarkDone = {})
            }
        }
    }

    private fun advanceToCircle() {
        compose.onNodeWithText("Dalej").performClick()
        compose.onNodeWithText("Dalej").performClick()
    }

    @Test
    fun aTeacherSeesTeacherNotesAndTheCircleAnswerKey() {
        render(UserPreferences.ROLE_TEACHER)

        compose.onNodeWithText("Notatki nauczyciela").assertExists()

        advanceToCircle()

        compose.onAllNodesWithText("Klucz odpowiedzi (nauczyciel)").assertCountEquals(3)
        compose.onNodeWithText("Czy alfa? — yes").assertExists()
    }

    @Test
    fun aLearnerSeesNeitherTeacherNotesNorAnswerKeys() {
        render(UserPreferences.ROLE_LEARNER)

        compose.onNodeWithText("Notatki nauczyciela").assertDoesNotExist()

        advanceToCircle()

        compose.onNodeWithText("Klucz odpowiedzi (nauczyciel)").assertDoesNotExist()
        compose.onNodeWithText("Czy alfa?").assertExists()
    }

    @Test
    fun theTalkSectionExplainsShadowingAndOffersTheGuidedSteps() {
        render(UserPreferences.ROLE_LEARNER)
        repeat(3) { compose.onNodeWithText("Dalej").performClick() }

        compose.onNodeWithText("Shadowing: posłuchaj, powtórz na głos, potem odtwórz jeszcze raz.").assertExists()
        compose.onAllNodesWithText("Posłuchaj").assertCountEquals(4)
    }

    @Test
    fun aLessonAlreadyMarkedDoneShowsTheDoneStateWithoutTheButton() {
        compose.setContent {
            EnglishLessonAppTheme {
                LessonReaderScreen(
                    lesson = lesson,
                    packId = "core",
                    role = UserPreferences.ROLE_LEARNER,
                    onBack = {},
                    onMarkDone = {},
                    done = true,
                )
            }
        }
        advanceToEnd()

        compose.onNodeWithText("Lekcja oznaczona jako zrobiona.").assertExists()
        compose.onNodeWithText("Oznacz jako zrobione").assertDoesNotExist()
    }

    private fun advanceToEnd() {
        repeat(7) { compose.onNodeWithText("Dalej").performClick() }
    }

    @Test
    fun theMarkDoneBarAppearsAtTheLastSectionAndMarksDone() {
        var marked = 0
        compose.setContent {
            EnglishLessonAppTheme {
                LessonReaderScreen(
                    lesson = lesson,
                    packId = "core",
                    role = UserPreferences.ROLE_LEARNER,
                    onBack = {},
                    onMarkDone = { marked++ },
                )
            }
        }
        compose.onNodeWithText("Oznacz jako zrobione").assertDoesNotExist()

        advanceToEnd()

        compose.onNodeWithText("Oznacz jako zrobione").assertExists()
        compose.onNodeWithText("Oznacz jako zrobione").performClick()

        compose.onNodeWithText("Lekcja oznaczona jako zrobiona.").assertExists()
        compose.onNodeWithText("Oznacz jako zrobione").assertDoesNotExist()
        assertTrue(marked == 1)
    }

    @Test
    fun theMarkDoneButtonSitsAboveTheNavigationBar() {
        // Simulate an edge-to-edge device whose window reports a navigation bar, then check the
        // sticky Mark-done button is padded clear of it. Without the bottom safe-drawing inset the
        // button would sit at the very bottom of the screen, underneath the navigation bar.
        render(UserPreferences.ROLE_LEARNER)
        advanceToEnd()

        val activity = compose.activity
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 200))
            .build()
        val host = findComposeView(activity.window.decorView) ?: error("ComposeView not found")
        ViewCompat.dispatchApplyWindowInsets(host, insets)
        compose.waitForIdle()

        val density = activity.resources.displayMetrics.density
        val navBarDp = (200f / density).dp
        val rootBottom = compose.onRoot().getBoundsInRoot().bottom
        val buttonBottom = compose.onNodeWithText("Oznacz jako zrobione").getBoundsInRoot().bottom

        assertTrue(
            "Mark-done button bottom ($buttonBottom dp) should be above the $navBarDp dp nav bar " +
                "(root bottom $rootBottom dp)",
            buttonBottom <= rootBottom - navBarDp,
        )
    }

    /** Finds the Compose host view so the test can feed it synthetic window insets directly. */
    private fun findComposeView(root: View): ComposeView? {
        if (root is ComposeView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findComposeView(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }
}
