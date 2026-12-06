package com.kimi.englishlessonapp.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsCacheKeyTest {

    @Test
    fun isStableForIdenticalInputs() {
        val first = TtsCacheKey.of("voice", 1.0f, 1.0f, "Dzień dobry")
        val second = TtsCacheKey.of("voice", 1.0f, 1.0f, "Dzień dobry")

        assertEquals(first, second)
    }

    @Test
    fun changesWithRateSoSlowNeverCollidesWithDefault() {
        val normal = TtsCacheKey.of("voice", 1.0f, 1.0f, "Dzień dobry")
        val slow = TtsCacheKey.of("voice", 0.75f, 1.0f, "Dzień dobry")

        assertNotEquals(normal, slow)
    }

    @Test
    fun changesWithVoice() {
        assertNotEquals(
            TtsCacheKey.of("voice-a", 1.0f, 1.0f, "x"),
            TtsCacheKey.of("voice-b", 1.0f, 1.0f, "x"),
        )
    }

    @Test
    fun changesWithPitch() {
        assertNotEquals(
            TtsCacheKey.of("voice", 1.0f, 1.0f, "x"),
            TtsCacheKey.of("voice", 1.0f, 1.5f, "x"),
        )
    }

    @Test
    fun changesWithText() {
        assertNotEquals(
            TtsCacheKey.of("voice", 1.0f, 1.0f, "a"),
            TtsCacheKey.of("voice", 1.0f, 1.0f, "b"),
        )
    }

    @Test
    fun fileNameCarriesTheHashAndWavExtension() {
        val fileName = TtsCacheKey.fileName("voice", 0.75f, 1.0f, "x")

        assertTrue(fileName.endsWith(".wav"))
        assertEquals(TtsCacheKey.of("voice", 0.75f, 1.0f, "x"), fileName.removeSuffix(".wav"))
    }
}
