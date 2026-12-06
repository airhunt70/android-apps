package com.kimi.englishlessonapp.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsStatusTest {

    private val selected = VoiceSelection.Selected(
        TtsVoiceInfo("v", "pl", isNetworkConnectionRequired = false, quality = 300),
    )

    @Test
    fun pendingIsNotInitialized() {
        assertEquals(
            TtsStatus.NOT_INITIALIZED,
            TtsStatusEvaluator.evaluate(TtsInitOutcome.PENDING, VoiceSelection.None),
        )
    }

    @Test
    fun engineFailureIsError() {
        assertEquals(
            TtsStatus.ERROR,
            TtsStatusEvaluator.evaluate(TtsInitOutcome.FAILURE, selected),
        )
    }

    @Test
    fun initializedWithAVoiceIsReady() {
        assertEquals(TtsStatus.READY, TtsStatusEvaluator.evaluate(TtsInitOutcome.SUCCESS, selected))
    }

    @Test
    fun initializedWithoutAVoiceDegradesToNoPolishVoice() {
        assertEquals(
            TtsStatus.NO_ENGLISH_VOICE,
            TtsStatusEvaluator.evaluate(TtsInitOutcome.SUCCESS, VoiceSelection.None),
        )
    }

    @Test
    fun onlyReadyCanSpeak() {
        assertTrue(TtsStatus.READY.canSpeak)
        assertFalse(TtsStatus.NOT_INITIALIZED.canSpeak)
        assertFalse(TtsStatus.NO_ENGLISH_VOICE.canSpeak)
        assertFalse(TtsStatus.ERROR.canSpeak)
    }
}
