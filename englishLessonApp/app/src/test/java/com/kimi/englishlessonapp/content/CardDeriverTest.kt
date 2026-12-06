package com.kimi.englishlessonapp.content

import com.kimi.englishlessonapp.lesson.LessonParser
import com.kimi.englishlessonapp.support.LessonFixture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardDeriverTest {
    private val lesson = LessonParser.parse(LessonFixture.json("lsn1", 1))
    private val cards = CardDeriver.derive("core", lesson)

    @Test
    fun derivesRecognitionAndProductionPairsForNewWords() {
        val stableId = StableId.of("alfa")
        val recognition = cards.single { it.type == CardType.RECOGNITION && it.stableId == stableId }
        val production = cards.single { it.type == CardType.PRODUCTION && it.stableId == stableId }
        assertEquals("alfa", recognition.prompt)
        assertEquals("alpha", recognition.answer)
        assertEquals("alpha", production.prompt)
        assertEquals("alfa", production.answer)
        assertEquals("core/lsn1/recognition/$stableId", recognition.cardKey)
        assertEquals("core/lsn1/production/$stableId", production.cardKey)
    }

    @Test
    fun derivesRecognitionFromGrammarExamplesWithAGloss() {
        val stableId = StableId.of("alfa.")
        assertTrue(cards.any { it.type == CardType.RECOGNITION && it.stableId == stableId })
    }

    @Test
    fun doesNotDeriveProductionWhenThereIsNoSingleCanonicalTarget() {
        val stableId = StableId.of("alfa.")
        assertTrue(cards.none { it.type == CardType.PRODUCTION && it.stableId == stableId })
    }

    @Test
    fun derivesProductionWhenTheExampleHasOneSpeakableSpan() {
        val json = LessonFixture.json("lsn1", 1).replace(
            "{ \"pl\": \"Alfa.\", \"gloss\": \"Alpha.\" }",
            "{ \"pl\": \"Alfa.\", \"gloss\": \"Alpha.\", \"speakable\": { \"speak\": [ \"Alfa\" ] } }",
        )
        val derived = CardDeriver.derive("core", LessonParser.parse(json))
        val stableId = StableId.of("alfa.")
        assertTrue(derived.any { it.type == CardType.PRODUCTION && it.stableId == stableId })
    }

    @Test
    fun limitsEachWordToOneClozePerLesson() {
        val clozeForAlfa = cards.filter {
            it.type == CardType.SENTENCE_CLOZE && it.answer.equals("Alfa", ignoreCase = true)
        }
        assertEquals(1, clozeForAlfa.size)
        assertTrue(clozeForAlfa.single().prompt.contains("___"))
    }

    @Test
    fun derivesAudioFirstForEveryTalkLine() {
        val audio = cards.filter { it.type == CardType.AUDIO_FIRST }
        assertEquals(lesson.talk.size, audio.size)
        assertTrue(audio.all { it.audioText == it.answer })
    }

    @Test(expected = DuplicateCardException::class)
    fun rejectsDuplicateTypeAndStableIdWithinALesson() {
        val json = LessonFixture.json("lsn1", 1)
            .replace("Alfa jest tutaj.", "Alfa i beta.")
            .replace("Beta jest tam.", "Alfa i beta.")
        CardDeriver.derive("core", LessonParser.parse(json))
    }

    @Test
    fun cardKeysAreStableAcrossRegeneration() {
        val first = CardDeriver.derive("core", lesson).map { it.cardKey }
        val second = CardDeriver.derive("core", lesson).map { it.cardKey }
        assertEquals(first, second)
    }
}
