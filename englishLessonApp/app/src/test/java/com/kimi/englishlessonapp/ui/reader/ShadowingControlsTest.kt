package com.kimi.englishlessonapp.ui.reader

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.tts.SpeechClip
import com.kimi.englishlessonapp.ui.theme.EnglishLessonAppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * The Talk shadowing control must be self-explanatory and step through Listen → Repeat aloud →
 * Play again, replaying the same clip at each step (SPEC "Deck extras").
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class ShadowingControlsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theSequenceAdvancesListenRepeatPlayAgain() {
        val played = mutableListOf<String>()
        compose.setContent {
            EnglishLessonAppTheme {
                ShadowingControls(SpeechClip("Dzień dobry."), enabled = true, onPlay = { played += it })
            }
        }

        compose.onNodeWithText("Posłuchaj").assertExists()
        compose.onNodeWithText("Powtórz na głos").assertDoesNotExist()
        compose.onNodeWithText("Odtwórz ponownie").assertDoesNotExist()

        compose.onNodeWithText("Posłuchaj").performClick()
        compose.onNodeWithText("Powtórz na głos").assertExists()
        compose.onNodeWithText("Odtwórz ponownie").assertDoesNotExist()

        compose.onNodeWithText("Powtórz na głos").performClick()
        compose.onNodeWithText("Odtwórz ponownie").assertExists()

        compose.onNodeWithText("Odtwórz ponownie").performClick()

        assertEquals(listOf("Dzień dobry.", "Dzień dobry.", "Dzień dobry."), played)
    }

    @Test
    fun disabledShadowingDoesNotPlay() {
        var plays = 0
        compose.setContent {
            EnglishLessonAppTheme {
                ShadowingControls(SpeechClip("Dzień dobry."), enabled = false, onPlay = { plays++ })
            }
        }

        compose.onNodeWithText("Posłuchaj").assertIsNotEnabled()

        assertEquals(0, plays)
    }
}
