package com.kimi.englishlessonapp.tts

import com.kimi.englishlessonapp.lesson.GrammarExample
import com.kimi.englishlessonapp.lesson.NewWord
import com.kimi.englishlessonapp.lesson.Speakable
import com.kimi.englishlessonapp.lesson.StorySentence
import com.kimi.englishlessonapp.lesson.TalkLine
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
            TalkLine("Ona", "Chciałabym kilo sera.", "I would like a kilo of cheese.", speakable = null),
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
