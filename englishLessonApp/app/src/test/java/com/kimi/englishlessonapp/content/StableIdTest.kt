package com.kimi.englishlessonapp.content

import org.junit.Assert.assertEquals
import org.junit.Test

class StableIdTest {
    @Test
    fun normalizationTrimsCollapsesAndLowercases() {
        assertEquals("poproszę chleb", StableId.normalize("  Poproszę   CHLEB  "))
    }

    @Test
    fun normalizationPreservesPolishDiacritics() {
        assertEquals("łódź ćma żaba", StableId.normalize("Łódź  Ćma Żaba"))
    }

    @Test
    fun equalNormalizedTextProducesEqualStableId() {
        assertEquals(StableId.of("Poproszę  chleb"), StableId.of("poproszę chleb"))
    }

    @Test
    fun sha1MatchesKnownVector() {
        assertEquals("da39a3ee5e6b4b0d3255bfef95601890afd80709", StableId.of(""))
    }

    @Test
    fun differentTextProducesDifferentStableId() {
        val a = StableId.of("woda")
        val b = StableId.of("wodę")
        org.junit.Assert.assertNotEquals(a, b)
    }
}
