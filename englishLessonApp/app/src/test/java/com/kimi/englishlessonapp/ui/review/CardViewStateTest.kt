package com.kimi.englishlessonapp.ui.review

import com.kimi.englishlessonapp.content.CardType
import com.kimi.englishlessonapp.prefs.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardViewStateTest {

    @Test
    fun recognitionShowsTextOnTheFrontAndAudioOnTheAnswer() {
        val view = CardView.of(CardType.RECOGNITION, "słowo", "word", "słowo", revealed = false)

        assertEquals("słowo", view.frontText)
        assertFalse(view.frontTextHidden)
        assertFalse(view.autoPlayAudio)
        assertNull(view.frontAudioText)
        assertEquals("słowo", view.answerAudioText)
    }

    @Test
    fun audioFirstAutoplaysOnTheFrontAndHidesItsTextUntilTap() {
        val front = CardView.of(CardType.AUDIO_FIRST, "", "Dzień dobry", "Dzień dobry", revealed = false)

        assertTrue(front.autoPlayAudio)
        assertTrue(front.frontTextHidden)
        assertEquals("Dzień dobry", front.frontAudioText)
        assertNull(front.answerAudioText)
    }

    @Test
    fun audioFirstRevealsItsTextOnTap() {
        val revealed = CardView.of(CardType.AUDIO_FIRST, "", "Dzień dobry", "Dzień dobry", revealed = true)
        assertFalse(revealed.frontTextHidden)
        assertEquals("Dzień dobry", revealed.frontText)
    }

    @Test
    fun onlyTeachersSeeTeacherContent() {
        assertTrue(ReviewAccess.canSeeTeacherContent(UserPreferences.ROLE_TEACHER))
        assertFalse(ReviewAccess.canSeeTeacherContent(UserPreferences.ROLE_LEARNER))
        assertFalse(ReviewAccess.canSeeTeacherContent("GUEST"))
    }
}
