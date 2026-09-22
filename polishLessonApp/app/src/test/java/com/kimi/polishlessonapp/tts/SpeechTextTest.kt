package com.kimi.polishlessonapp.tts

import com.kimi.polishlessonapp.lesson.GrammarExample
import com.kimi.polishlessonapp.lesson.NewWord
import com.kimi.polishlessonapp.lesson.Speakable
import com.kimi.polishlessonapp.lesson.Speaker
import com.kimi.polishlessonapp.lesson.StorySentence
import com.kimi.polishlessonapp.lesson.TalkLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {

    @Test
    fun storySentenceUsesPolishAndCarriesEmphasis() {
        val clip = SpeechText.storySentence(
            StorySentence("Dzień dobry.", "Good morning.", pattern = true, speakable = Speakable(listOf("dobry"))),
        )

        assertEquals("Dzień dobry.", clip.audioText)
        assertEquals(listOf("dobry"), clip.emphasis)
        assertTrue(clip.hasEmphasis)
    }

    @Test
    fun storySentenceWithoutSpeakableHasNoEmphasis() {
        val clip = SpeechText.storySentence(StorySentence("Ala ma kota.", null, pattern = false, speakable = null))

        assertEquals("Ala ma kota.", clip.audioText)
        assertFalse(clip.hasEmphasis)
    }

    @Test
    fun talkLineNeverSpeaksTheEnglishGloss() {
        val clip = SpeechText.talkLine(
            TalkLine(Speaker.WIFE, "Chciałabym kilo sera.", "I would like a kilo of cheese.", speakable = null),
        )

        assertEquals("Chciałabym kilo sera.", clip.audioText)
    }

    @Test
    fun grammarExampleUsesPolish() {
        val clip = SpeechText.grammarExample(
            GrammarExample("Poproszę wodę.", "Water, please.", speakable = Speakable(listOf("wodę"))),
        )

        assertEquals("Poproszę wodę.", clip.audioText)
        assertEquals(listOf("wodę"), clip.emphasis)
    }

    @Test
    fun newWordPrefersTheSurfaceFormAndNeverTheGloss() {
        val surface = NewWord("woda", "water", surface = "wodę", pos = null, gender = "f", freqRank = null)
        val lemmaOnly = NewWord("chleb", "bread", surface = null, pos = null, gender = "m", freqRank = null)

        assertEquals("wodę", SpeechText.newWord(surface).audioText)
        assertEquals("chleb", SpeechText.newWord(lemmaOnly).audioText)
    }
}
