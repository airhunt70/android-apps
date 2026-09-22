package com.kimi.polishlessonapp.ui.reader

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.polishlessonapp.tts.SpeechClip
import com.kimi.polishlessonapp.ui.theme.PolishLessonAppTheme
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
            PolishLessonAppTheme {
                ShadowingControls(SpeechClip("Dzień dobry."), enabled = true, onPlay = { played += it })
            }
        }

        compose.onNodeWithText("Listen").assertExists()
        compose.onNodeWithText("Repeat aloud").assertDoesNotExist()
        compose.onNodeWithText("Play again").assertDoesNotExist()

        compose.onNodeWithText("Listen").performClick()
        compose.onNodeWithText("Repeat aloud").assertExists()
        compose.onNodeWithText("Play again").assertDoesNotExist()

        compose.onNodeWithText("Repeat aloud").performClick()
        compose.onNodeWithText("Play again").assertExists()

        compose.onNodeWithText("Play again").performClick()

        assertEquals(listOf("Dzień dobry.", "Dzień dobry.", "Dzień dobry."), played)
    }

    @Test
    fun disabledShadowingDoesNotPlay() {
        var plays = 0
        compose.setContent {
            PolishLessonAppTheme {
                ShadowingControls(SpeechClip("Dzień dobry."), enabled = false, onPlay = { plays++ })
            }
        }

        compose.onNodeWithText("Listen").assertIsNotEnabled()

        assertEquals(0, plays)
    }
}
