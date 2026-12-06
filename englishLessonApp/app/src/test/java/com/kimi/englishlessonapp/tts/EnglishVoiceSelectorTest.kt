package com.kimi.englishlessonapp.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishVoiceSelectorTest {

    private fun voice(
        name: String,
        language: String = "en",
        networkRequired: Boolean = false,
        quality: Int = 300,
        features: Set<String> = emptySet(),
    ) = TtsVoiceInfo(
        name = name,
        language = language,
        isNetworkConnectionRequired = networkRequired,
        quality = quality,
        features = features,
    )

    private fun selectedName(selection: VoiceSelection): String? =
        (selection as? VoiceSelection.Selected)?.voice?.name

    @Test
    fun returnsNoneForAnEmptyVoiceList() {
        assertEquals(VoiceSelection.None, EnglishVoiceSelector.select(emptyList()))
    }

    @Test
    fun rejectsVoicesThatOnlySupportNetworkSynthesis() {
        val network = voice("net", features = setOf(TtsVoiceInfo.FEATURE_NETWORK_SYNTHESIS))

        assertEquals(VoiceSelection.None, EnglishVoiceSelector.select(listOf(network)))
    }

    @Test
    fun rejectsVoicesThatRequireANetworkConnection() {
        val networkRequired = voice("net", networkRequired = true)

        assertEquals(VoiceSelection.None, EnglishVoiceSelector.select(listOf(networkRequired)))
    }

    @Test
    fun ignoresVoicesThatAreListedButNotInstalled() {
        val notInstalled = voice("listed", features = setOf(TtsVoiceInfo.FEATURE_NOT_INSTALLED))

        assertEquals(VoiceSelection.None, EnglishVoiceSelector.select(listOf(notInstalled)))
    }

    @Test
    fun ignoresAnUninstalledPreferredVoiceAndFallsBackToAnother() {
        val notInstalled = voice("listed", quality = 900, features = setOf(TtsVoiceInfo.FEATURE_NOT_INSTALLED))
        val usable = voice("usable", quality = 100)

        assertEquals(
            "usable",
            selectedName(EnglishVoiceSelector.select(listOf(notInstalled, usable), preferredName = "listed")),
        )
    }

    @Test
    fun usableOfflineEnglishIsBestFirstAndExcludesUninstalledAndNetwork() {
        val uninstalled = voice("uninstalled", quality = 900, features = setOf(TtsVoiceInfo.FEATURE_NOT_INSTALLED))
        val network = voice("network", features = setOf(TtsVoiceInfo.FEATURE_NETWORK_SYNTHESIS))
        val low = voice("low", quality = 100, features = setOf(TtsVoiceInfo.FEATURE_EMBEDDED_SYNTHESIS))
        val high = voice("high", quality = 400, features = setOf(TtsVoiceInfo.FEATURE_EMBEDDED_SYNTHESIS))

        val names = EnglishVoiceSelector
            .usableOfflineEnglish(listOf(network, low, uninstalled, high))
            .map { it.name }

        assertEquals(listOf("high", "low"), names)
    }

    @Test
    fun usableOfflineEnglishPromotesASurvivingPreferredVoiceToTheFront() {
        val preferred = voice("preferred", quality = 100)
        val better = voice("better", quality = 500)

        val names = EnglishVoiceSelector
            .usableOfflineEnglish(listOf(preferred, better), preferredName = "preferred")
            .map { it.name }

        assertEquals(listOf("preferred", "better"), names)
    }

    @Test
    fun ignoresNonEnglishLanguages() {
        val english = voice("en", language = "en")
        val polish = voice("pl", quality = 100)

        assertEquals("en", selectedName(EnglishVoiceSelector.select(listOf(polish, english))))
    }

    @Test
    fun prefersEmbeddedOverHigherQualityNonEmbedded() {
        val highQuality = voice("cloud", quality = 500)
        val embedded = voice("local", quality = 100, features = setOf(TtsVoiceInfo.FEATURE_EMBEDDED_SYNTHESIS))

        assertEquals("local", selectedName(EnglishVoiceSelector.select(listOf(highQuality, embedded))))
    }

    @Test
    fun picksHighestQualityAmongEmbeddedVoices() {
        val low = voice("low", quality = 100, features = setOf(TtsVoiceInfo.FEATURE_EMBEDDED_SYNTHESIS))
        val high = voice("high", quality = 400, features = setOf(TtsVoiceInfo.FEATURE_EMBEDDED_SYNTHESIS))

        assertEquals("high", selectedName(EnglishVoiceSelector.select(listOf(low, high))))
    }

    @Test
    fun honoursAPreferredVoiceWhenItSurvivesTheOfflineFilter() {
        val preferred = voice("preferred", quality = 100)
        val better = voice("better", quality = 500)

        assertEquals(
            "preferred",
            selectedName(EnglishVoiceSelector.select(listOf(preferred, better), preferredName = "preferred")),
        )
    }

    @Test
    fun ignoresAPreferredNetworkOnlyVoice() {
        val network = voice("preferred", features = setOf(TtsVoiceInfo.FEATURE_NETWORK_SYNTHESIS))
        val offline = voice("offline", quality = 100)

        assertEquals(
            "offline",
            selectedName(EnglishVoiceSelector.select(listOf(network, offline), preferredName = "preferred")),
        )
    }

    @Test
    fun ignoresAStalePreferenceAndFallsBackToTheBestOfflineVoice() {
        val offline = voice("offline", quality = 100)

        assertEquals("offline", selectedName(EnglishVoiceSelector.select(listOf(offline), preferredName = "gone")))
    }

    @Test
    fun selectionIsDeterministicForEqualRankedVoices() {
        val a = voice("alpha", quality = 300, features = setOf(TtsVoiceInfo.FEATURE_EMBEDDED_SYNTHESIS))
        val b = voice("beta", quality = 300, features = setOf(TtsVoiceInfo.FEATURE_EMBEDDED_SYNTHESIS))

        val first = selectedName(EnglishVoiceSelector.select(listOf(a, b)))
        val second = selectedName(EnglishVoiceSelector.select(listOf(b, a)))
        assertEquals(first, second)
        assertTrue(first == "alpha" || first == "beta")
    }
}
