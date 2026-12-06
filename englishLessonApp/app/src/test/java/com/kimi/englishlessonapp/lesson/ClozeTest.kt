package com.kimi.englishlessonapp.lesson

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClozeTest {

    @Test
    fun hasBlankAndCountDetectTheAuthoredMarker() {
        assertTrue(Cloze.hasBlank("Poproszę chleb ___ mleko. (i)"))
        assertFalse(Cloze.hasBlank("Choose: kilo ser / kilo sera"))
        assertEquals(1, Cloze.blankCount("Poproszę ___ wodę. (jeszcze)"))
        assertEquals(2, Cloze.blankCount("Bułka: 2 zł → ___ złote.  Ser: 5 zł → ___ złotych."))
    }

    @Test
    fun segmentsSplitAroundEveryBlank() {
        assertEquals(
            listOf("Poproszę chleb ", " mleko. (i)"),
            Cloze.segments("Poproszę chleb ___ mleko. (i)"),
        )
        assertEquals(
            listOf("Bułka: 2 zł → ", " złote.  Ser: 5 zł → ", " złotych."),
            Cloze.segments("Bułka: 2 zł → ___ złote.  Ser: 5 zł → ___ złotych."),
        )
    }

    @Test
    fun perBlankAnswersReturnsTheSingleAnswerForOneBlank() {
        assertEquals(listOf("i"), Cloze.perBlankAnswers("i", 1))
        assertEquals(listOf("sera"), Cloze.perBlankAnswers("sera", 1))
    }

    @Test
    fun perBlankAnswersSplitsMultiBlankOnTheSlashDelimiterPositionally() {
        assertEquals(
            listOf("dwa złote", "pięć złotych"),
            Cloze.perBlankAnswers("dwa złote / pięć złotych", 2),
        )
    }

    @Test
    fun perBlankAnswersFallsBackToTheWholeAnswerWhenCountsMismatch() {
        assertEquals(
            listOf("jeden"),
            Cloze.perBlankAnswers("jeden", 3),
        )
    }

    @Test
    fun perBlankAnswersReturnsEmptyForABlankAnswer() {
        assertEquals(emptyList<String>(), Cloze.perBlankAnswers("", 1))
        assertEquals(emptyList<String>(), Cloze.perBlankAnswers("", 2))
    }

    @Test
    fun normalizeTrimsCollapsesAndCaseFolds() {
        assertEquals("poproszę wodę", Cloze.normalize("  Poproszę   WODĘ  "))
    }

    @Test
    fun normalizeStripsLeadingAndTrailingSentencePunctuation() {
        assertEquals("ile to kosztuje", Cloze.normalize("Ile to kosztuje?"))
        assertEquals("ile to kosztuje", Cloze.normalize("Ile to kosztuje…"))
        assertEquals("dwa złote", Cloze.normalize("Dwa złote."))
        assertEquals("poproszę wodę", Cloze.normalize("Poproszę wodę;"))
    }

    @Test
    fun normalizePreservesInternalPunctuation() {
        assertEquals("raz, dwa", Cloze.normalize("Raz, dwa."))
        assertEquals("sto pięćdziesiąt", Cloze.normalize("Sto pięćdziesiąt!"))
    }

    @Test
    fun stripDiacriticsFlattensAllPolishDiacritics() {
        assertEquals("zolc cma zez", Cloze.stripDiacritics("żółć ćma żęż"))
        assertEquals("zolc cma zez loDz", Cloze.stripDiacritics("Żółć ćma żęż ŁÓDŹ"))
    }

    @Test
    fun exactMatchIsCorrectIgnoringCaseAndWhitespace() {
        assertEquals(ClozeResult.CORRECT, Cloze.check("wodę", "WODĘ"))
        assertEquals(ClozeResult.CORRECT, Cloze.check("  wodę  ", "wodę"))
        assertEquals(ClozeResult.CORRECT, Cloze.check("ile to kosztuje?", "Ile to kosztuje?"))
    }

    @Test
    fun aPunctuationOnlyDifferenceIsCorrect() {
        assertEquals(ClozeResult.CORRECT, Cloze.check("Ile to kosztuje", "Ile to kosztuje?"))
        assertEquals(ClozeResult.CORRECT, Cloze.check("dwa złote.", "Dwa złote"))
    }

    @Test
    fun aPunctuationAndDiacriticDifferenceIsClose() {
        assertEquals(ClozeResult.CLOSE, Cloze.check("piec zlotych", "pięć złotych."))
    }

    @Test
    fun diacriticOnlyDifferenceIsClose() {
        assertEquals(ClozeResult.CLOSE, Cloze.check("masla", "masła"))
        assertEquals(ClozeResult.CLOSE, Cloze.check("bulke", "bułkę"))
        assertEquals(ClozeResult.CLOSE, Cloze.check("WODE", "wodę"))
    }

    @Test
    fun aDifferentFormIsIncorrect() {
        assertEquals(ClozeResult.INCORRECT, Cloze.check("ser", "sera"))
        assertEquals(ClozeResult.INCORRECT, Cloze.check("woda", "wodę"))
        assertEquals(ClozeResult.INCORRECT, Cloze.check("kilo ser", "kilo sera"))
    }

    @Test
    fun anEmptyAnswerIsIncorrect() {
        assertEquals(ClozeResult.INCORRECT, Cloze.check("", "sera"))
        assertEquals(ClozeResult.INCORRECT, Cloze.check("   ", "sera"))
    }

    @Test
    fun aSpeakSentenceWithALeadingInstructionIsCorrectWhenItsSuffixMatchesTheModel() {
        // Real content: `text` carries an English instruction prefix, `model` is only the Polish.
        assertEquals(
            ClozeResult.CORRECT,
            Cloze.checkSentence(
                "Two things from a real shop: Poproszę chleb i wodę .",
                "Poproszę chleb i wodę.",
            ),
        )
        assertEquals(
            ClozeResult.CORRECT,
            Cloze.checkSentence("Poproszę chleb i wodę .", "Poproszę chleb i wodę."),
        )
    }

    @Test
    fun aSpeakSentenceDiffersOnlyByDiacriticsIsClose() {
        assertEquals(
            ClozeResult.CLOSE,
            Cloze.checkSentence("Poproszę chleb i wode .", "Poproszę chleb i wodę."),
        )
    }

    @Test
    fun aSpeakSentenceThatDoesNotEndWithTheModelIsIncorrect() {
        assertEquals(
            ClozeResult.INCORRECT,
            Cloze.checkSentence("Poproszę ser i wodę .", "Poproszę chleb i wodę."),
        )
        assertEquals(ClozeResult.INCORRECT, Cloze.checkSentence("cokolwiek", ""))
    }
}
