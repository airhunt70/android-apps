package com.kimi.polishlessonapp.ui.reader

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.polishlessonapp.lesson.Lesson
import com.kimi.polishlessonapp.lesson.LessonParser
import com.kimi.polishlessonapp.lesson.PracticeItem
import com.kimi.polishlessonapp.lesson.PracticeType
import com.kimi.polishlessonapp.lesson.SpeakLine
import com.kimi.polishlessonapp.prefs.UserPreferences
import com.kimi.polishlessonapp.support.LessonFixture
import com.kimi.polishlessonapp.ui.theme.PolishLessonAppTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Real-Compose coverage of the reader's interactive fill-in-the-blank Practice: tap a blank, type,
 * submit, and observe correct / close / incorrect feedback, multi-blank evaluation, and the
 * Learner answer-key leak (nothing before submit). A tall qualifier composes the Practice section
 * without LazyColumn scrolling.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(qualifiers = "w400dp-h3200dp")
class ClozePracticeTest {

    @get:Rule
    val compose = createComposeRule()

    private fun gap(prompt: String, answer: String) =
        PracticeItem(PracticeType.GAP, prompt, null, answer, false)

    private fun order(prompt: String, options: List<String>, answer: String) =
        PracticeItem(PracticeType.ORDER, prompt, options, answer, false)

    private fun choose(prompt: String, options: List<String>, answer: String) =
        PracticeItem(PracticeType.CHOOSE, prompt, options, answer, false)

    private fun hasStateDescriptionContaining(needle: String) = SemanticsMatcher(
        "stateDescription contains \"$needle\"",
    ) { node ->
        node.config.getOrNull(SemanticsProperties.StateDescription)?.contains(needle) == true
    }

    private fun render(lesson: Lesson, role: String = UserPreferences.ROLE_LEARNER) {
        compose.setContent {
            PolishLessonAppTheme {
                LessonReaderScreen(lesson = lesson, packId = "core", role = role, onBack = {}, onMarkDone = {})
            }
        }
    }

    private fun advanceToPractice() {
        repeat(5) { compose.onNodeWithText("Continue").performClick() }
    }

    private fun awaitText(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun typingTheCorrectAnswerShowsCorrectFeedback() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(gap("Chciałabym kilo ___ (ser).", "sera")),
        ))
        advanceToPractice()

        compose.onNodeWithTag("gap-1-0").performTextInput("sera")
        compose.onNodeWithTag("gap-1-check").performClick()

        awaitText("Correct!")
        compose.onNodeWithText("Correct!").assertExists()
        compose.onNodeWithText("The answer is sera").assertDoesNotExist()
    }

    @Test
    fun aWrongAnswerRevealsTheCorrectForm() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(gap("Chciałabym kilo ___ (ser).", "sera")),
        ))
        advanceToPractice()

        compose.onNodeWithTag("gap-1-0").performTextInput("ser")
        compose.onNodeWithTag("gap-1-check").performClick()

        awaitText("The answer is sera")
        compose.onNodeWithText("The answer is sera").assertExists()
        compose.onNodeWithText("Correct!").assertDoesNotExist()
        // N3: the blank keeps a clean label in contentDescription and puts its state (with the
        // revealed answer) in stateDescription, so the typed text stays readable.
        compose.onNodeWithTag("gap-1-0").assert(hasContentDescription("Fill in blank 1 of 1"))
        compose.onNodeWithTag("gap-1-0").assert(hasStateDescriptionContaining("sera"))
    }

    @Test
    fun aDiacriticOnlyDifferenceIsRevealedAsClose() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(gap("Poproszę ___ (bułka).", "bułkę")),
        ))
        advanceToPractice()

        compose.onNodeWithTag("gap-1-0").performTextInput("bulke")
        compose.onNodeWithTag("gap-1-check").performClick()

        awaitText("Close — the correct spelling is bułkę")
        compose.onNodeWithText("Close — the correct spelling is bułkę").assertExists()
    }

    @Test
    fun multipleBlanksAreAllAnswerableAndCheckedIndependently() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(
                gap("Bułka: 2 zł → ___ złote.  Ser: 5 zł → ___ złotych.", "dwa złote / pięć złotych"),
            ),
        ))
        advanceToPractice()

        compose.onNodeWithTag("gap-1-0").performTextInput("dwa złote")
        compose.onNodeWithTag("gap-1-1").performTextInput("zle")
        compose.onNodeWithTag("gap-1-check").performClick()

        awaitText("Blank 2 — the answer is pięć złotych")
        compose.onNodeWithText("Blank 2 — the answer is pięć złotych").assertExists()
        compose.onNodeWithText("Blank 1 — the answer is dwa złote").assertDoesNotExist()
    }

    @Test
    fun aLearnerDoesNotSeeTheAnswerBeforeSubmitting() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(gap("Chciałabym kilo ___ (ser).", "sera")),
        ))
        advanceToPractice()

        compose.onNodeWithText("sera").assertDoesNotExist()
        compose.onNodeWithText("Answer key (teacher)").assertDoesNotExist()
        compose.onNodeWithText("Correct!").assertDoesNotExist()
        compose.onAllNodes(hasContentDescription("sera", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasStateDescriptionContaining("sera")).assertCountEquals(0)
    }

    @Test
    fun aTeacherStillSeesTheAnswerKeyForAGapItem() {
        render(
            LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
                practice = listOf(gap("Chciałabym kilo ___ (ser).", "sera")),
            ),
            role = UserPreferences.ROLE_TEACHER,
        )
        advanceToPractice()

        compose.onNodeWithText("sera").assertExists()
        compose.onAllNodesWithText("Check").assertCountEquals(0)
        compose.onNodeWithTag("gap-1-0").assertDoesNotExist()
    }

    @Test
    fun anUntouchedBlankIsUnansweredAndDoesNotRevealItsAnswer() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(
                gap("Bułka: 2 zł → ___ złote.  Ser: 5 zł → ___ złotych.", "dwa złote / pięć złotych"),
            ),
        ))
        advanceToPractice()

        compose.onNodeWithTag("gap-1-0").performTextInput("dwa złote")
        compose.onNodeWithTag("gap-1-check").performClick()

        compose.onNodeWithText("Blank 2 — the answer is pięć złotych").assertDoesNotExist()
        compose.onNodeWithText("Blank 1 — the answer is dwa złote").assertDoesNotExist()
        compose.onNodeWithText("Correct!").assertDoesNotExist()
    }

    @Test
    fun typedAnswersAndResultsSurviveConfigurationChange() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            PolishLessonAppTheme {
                LessonReaderScreen(
                    lesson = LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
                        practice = listOf(gap("Chciałabym kilo ___ (ser).", "sera")),
                    ),
                    packId = "core",
                    role = UserPreferences.ROLE_LEARNER,
                    onBack = {},
                    onMarkDone = {},
                )
            }
        }

        advanceToPractice()
        compose.onNodeWithTag("gap-1-0").performTextInput("ser")
        compose.onNodeWithTag("gap-1-check").performClick()
        awaitText("The answer is sera")

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("The answer is sera").assertExists()
        compose.onNodeWithTag("gap-1-0").assertTextEquals("ser")
    }

    @Test
    fun multipleGapItemsKeepIndependentState() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(
                gap("Chciałabym kilo ___ (ser).", "sera"),
                gap("Pół kilo ___ (masło).", "masła"),
            ),
        ))
        advanceToPractice()

        compose.onNodeWithTag("gap-1-0").performTextInput("sera")
        compose.onNodeWithTag("gap-2-0").performTextInput("masla")
        compose.onNodeWithTag("gap-1-check").performClick()

        awaitText("Correct!")
        compose.onNodeWithText("Correct!").assertExists()
        compose.onNodeWithTag("gap-2-0").assertTextEquals("masla")
    }

    @Test
    fun anIntermediateBlanksNextImeActionAdvancesFocusToTheNextBlank() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(
                gap("Bułka: 2 zł → ___ złote.  Ser: 5 zł → ___ złotych.", "dwa złote / pięć złotych"),
            ),
        ))
        advanceToPractice()

        compose.onNodeWithTag("gap-1-0").performClick()
        compose.onNodeWithTag("gap-1-0").performImeAction()

        compose.onNodeWithTag("gap-1-1").assertIsFocused()
    }

    @Test
    fun tappingOrderTokensInCanonicalOrderShowsCorrect() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(order("Put in order.", listOf("a", "b", "c"), "a → b → c")),
        ))
        advanceToPractice()

        compose.onNodeWithTag("order-1-token-0").performClick()
        compose.onNodeWithTag("order-1-token-1").performClick()
        compose.onNodeWithTag("order-1-token-2").performClick()
        compose.onNodeWithTag("order-1-check").performClick()

        awaitText("Correct!")
        compose.onNodeWithText("Correct!").assertExists()
    }

    @Test
    fun tappingOrderTokensOutOfOrderRevealsTheCanonicalOrder() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(order("Put in order.", listOf("a", "b", "c"), "a → b → c")),
        ))
        advanceToPractice()

        compose.onNodeWithTag("order-1-token-1").performClick()
        compose.onNodeWithTag("order-1-token-0").performClick()
        compose.onNodeWithTag("order-1-token-2").performClick()
        compose.onNodeWithTag("order-1-check").performClick()

        awaitText("Not in the right order — the answer is a → b → c")
        compose.onNodeWithText("Not in the right order — the answer is a → b → c").assertExists()
        compose.onNodeWithText("Correct!").assertDoesNotExist()
    }

    @Test
    fun aTeacherSeesOrderTokensStaticallyWithoutCheck() {
        render(
            LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
                practice = listOf(order("Put in order.", listOf("a", "b", "c"), "a → b → c")),
            ),
            role = UserPreferences.ROLE_TEACHER,
        )
        advanceToPractice()

        compose.onNodeWithTag("order-1-check").assertDoesNotExist()
        compose.onNodeWithText("a → b → c").assertExists()
    }

    @Test
    fun pickingTheCorrectChooseOptionShowsCorrect() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(choose("Choose: byłem / byłam", listOf("byłem", "byłam"), "byłam")),
        ))
        advanceToPractice()

        compose.onNodeWithTag("choose-1-option-1").performClick()
        compose.onNodeWithTag("choose-1-check").performClick()

        awaitText("Correct!")
        compose.onNodeWithText("Correct!").assertExists()
    }

    @Test
    fun pickingTheWrongChooseOptionRevealsTheAnswer() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(choose("Choose: byłem / byłam", listOf("byłem", "byłam"), "byłam")),
        ))
        advanceToPractice()

        compose.onNodeWithTag("choose-1-option-0").performClick()
        compose.onNodeWithTag("choose-1-check").performClick()

        awaitText("The answer is byłam")
        compose.onNodeWithText("The answer is byłam").assertExists()
        compose.onNodeWithText("Correct!").assertDoesNotExist()
    }

    @Test
    fun theChooseCheckIsDisabledUntilAnOptionIsPicked() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(choose("Choose: byłem / byłam", listOf("byłem", "byłam"), "byłam")),
        ))
        advanceToPractice()

        compose.onNodeWithTag("choose-1-check").assertIsNotEnabled()
        compose.onNodeWithTag("choose-1-option-0").performClick()
        compose.onNodeWithTag("choose-1-check").assertIsEnabled()
    }

    @Test
    fun aTeacherSeesChooseOptionsStaticallyWithoutCheck() {
        render(
            LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
                practice = listOf(choose("Choose: byłem / byłam", listOf("byłem", "byłam"), "byłam")),
            ),
            role = UserPreferences.ROLE_TEACHER,
        )
        advanceToPractice()

        compose.onNodeWithTag("choose-1-check").assertDoesNotExist()
        compose.onNodeWithText("byłam").assertExists()
    }

    @Test
    fun aChooseItemWhoseAnswerMatchesNoOptionFallsBackToStaticText() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(choose("Choose: a / b", listOf("a", "b"), "c")),
        ))
        advanceToPractice()

        compose.onNodeWithTag("choose-1-check").assertDoesNotExist()
        compose.onNodeWithText("Choose: a / b", substring = true).assertExists()
    }

    @Test
    fun chooseOptionsExposeASingleRadioNodeEach() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(choose("Choose: byłem / byłam", listOf("byłem", "byłam"), "byłam")),
        ))
        advanceToPractice()

        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        compose.onAllNodes(radio).assertCountEquals(2)
        compose.onNodeWithTag("choose-1-option-0").assertIsNotSelected()
        compose.onNodeWithTag("choose-1-option-1").assertIsNotSelected()

        compose.onNodeWithTag("choose-1-option-1").performClick()

        compose.onNodeWithTag("choose-1-option-1").assertIsSelected()
        compose.onNodeWithTag("choose-1-option-0").assertIsNotSelected()
        compose.onAllNodes(radio).assertCountEquals(2)
    }

    @Test
    fun pickingAnotherOptionClearsThePreviousChooseFeedback() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            practice = listOf(choose("Choose: byłem / byłam", listOf("byłem", "byłam"), "byłam")),
        ))
        advanceToPractice()

        compose.onNodeWithTag("choose-1-option-0").performClick()
        compose.onNodeWithTag("choose-1-check").performClick()
        awaitText("The answer is byłam")

        compose.onNodeWithTag("choose-1-option-1").performClick()

        compose.onNodeWithText("The answer is byłam").assertDoesNotExist()
        compose.onNodeWithText("Correct!").assertDoesNotExist()
        compose.onNodeWithTag("choose-1-check").assertIsEnabled()
    }

    @Test
    fun aSpeakModelIsScoredByCheck() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            speak = listOf(SpeakLine("Poproszę ___ i ___ .", "Poproszę chleb i wodę.")),
        ))
        repeat(6) { compose.onNodeWithText("Continue").performClick() }

        compose.onNodeWithTag("speak-0-0").performTextInput("chleb")
        compose.onNodeWithTag("speak-0-1").performTextInput("wodę")
        compose.onNodeWithTag("speak-0-check").performClick()

        awaitText("Correct!")
        compose.onNodeWithText("Correct!").assertExists()
    }

    @Test
    fun aSpeakModelIsScoredWhenTheTextHasAnInstructionPrefix() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            speak = listOf(
                SpeakLine("Two things from a real shop: Poproszę ___ i ___ .", "Poproszę chleb i wodę."),
            ),
        ))
        repeat(6) { compose.onNodeWithText("Continue").performClick() }

        compose.onNodeWithTag("speak-0-0").performTextInput("chleb")
        compose.onNodeWithTag("speak-0-1").performTextInput("wodę")
        compose.onNodeWithTag("speak-0-check").performClick()

        awaitText("Correct!")
        compose.onNodeWithText("Correct!").assertExists()
    }

    @Test
    fun theSpeakCheckStaysDisabledUntilEveryBlankIsFilled() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            speak = listOf(SpeakLine("Poproszę ___ i ___ .", "Poproszę chleb i wodę.")),
        ))
        repeat(6) { compose.onNodeWithText("Continue").performClick() }

        compose.onNodeWithTag("speak-0-0").performTextInput("chleb")
        compose.onNodeWithTag("speak-0-check").assertIsNotEnabled()
    }

    @Test
    fun theSpeakPlayButtonIsHiddenUntilTheModelIsChecked() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            speak = listOf(SpeakLine("Poproszę ___ i ___ .", "Poproszę chleb i wodę.")),
        ))
        repeat(6) { compose.onNodeWithText("Continue").performClick() }

        compose.onNodeWithTag("speak-0-play").assertDoesNotExist()

        compose.onNodeWithTag("speak-0-0").performTextInput("chleb")
        compose.onNodeWithTag("speak-0-1").performTextInput("wodę")
        compose.onNodeWithTag("speak-0-check").performClick()

        awaitText("Correct!")
        compose.onNodeWithTag("speak-0-play").assertExists()
    }

    @Test
    fun aWrongSpeakModelAnswerRevealsTheModel() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            speak = listOf(SpeakLine("Poproszę ___ i ___ .", "Poproszę chleb i wodę.")),
        ))
        repeat(6) { compose.onNodeWithText("Continue").performClick() }

        compose.onNodeWithTag("speak-0-0").performTextInput("ser")
        compose.onNodeWithTag("speak-0-1").performTextInput("wodę")
        compose.onNodeWithTag("speak-0-check").performClick()

        awaitText("The answer is Poproszę chleb i wodę.")
        compose.onNodeWithText("The answer is Poproszę chleb i wodę.").assertExists()
    }

    @Test
    fun aModelledSpeakLineWithoutBlanksShowsPlayAndNoCheck() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            speak = listOf(SpeakLine("Dzień dobry.", "Dzień dobry.")),
        ))
        repeat(6) { compose.onNodeWithText("Continue").performClick() }

        compose.onNodeWithText("Dzień dobry.").assertExists()
        compose.onNodeWithTag("speak-0-play").assertExists()
        compose.onNodeWithTag("speak-0-check").assertDoesNotExist()
    }

    @Test
    fun aFreeSpeakLineIsSayAloudOnlyWithNoFieldsPlayOrCheck() {
        render(LessonParser.parse(LessonFixture.json("lsn1", 1)).copy(
            speak = listOf(SpeakLine("Poproszę ___ i ___ .", null)),
        ))
        repeat(6) { compose.onNodeWithText("Continue").performClick() }

        compose.onNodeWithText("Poproszę ___ i ___ .").assertExists()
        compose.onNodeWithTag("speak-0-0").assertDoesNotExist()
        compose.onNodeWithTag("speak-0-check").assertDoesNotExist()
        compose.onNodeWithTag("speak-0-play").assertDoesNotExist()
        compose.onNodeWithText("Correct!").assertDoesNotExist()
    }
}
