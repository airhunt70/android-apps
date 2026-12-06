package com.kimi.englishlessonapp.tts

import com.kimi.englishlessonapp.content.CardType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioPlacementTest {

    @Test
    fun recognitionAudioLivesOnTheAnswerSide() {
        assertEquals(AudioSurface.ANSWER, AudioPlacement.surfaceFor(CardType.RECOGNITION))
        assertFalse(AudioPlacement.shouldAutoPlay(CardType.RECOGNITION))
        assertFalse(AudioPlacement.hidesFrontTextUntilTap(CardType.RECOGNITION))
    }

    @Test
    fun productionAudioLivesOnTheAnswerSide() {
        assertEquals(AudioSurface.ANSWER, AudioPlacement.surfaceFor(CardType.PRODUCTION))
        assertFalse(AudioPlacement.shouldAutoPlay(CardType.PRODUCTION))
    }

    @Test
    fun sentenceClozeAudioLivesOnTheAnswerSide() {
        assertEquals(AudioSurface.ANSWER, AudioPlacement.surfaceFor(CardType.SENTENCE_CLOZE))
        assertFalse(AudioPlacement.shouldAutoPlay(CardType.SENTENCE_CLOZE))
    }

    @Test
    fun audioFirstIsTheOnlyAutoPlayingFrontException() {
        assertEquals(AudioSurface.AUDIO_FIRST_FRONT, AudioPlacement.surfaceFor(CardType.AUDIO_FIRST))
        assertTrue(AudioPlacement.shouldAutoPlay(CardType.AUDIO_FIRST))
        assertTrue(AudioPlacement.hidesFrontTextUntilTap(CardType.AUDIO_FIRST))
    }

    @Test
    fun onlyAudioFirstAutoPlays() {
        val autoPlaying = CardType.entries.filter(AudioPlacement::shouldAutoPlay)
        assertEquals(listOf(CardType.AUDIO_FIRST), autoPlaying)
    }
}
