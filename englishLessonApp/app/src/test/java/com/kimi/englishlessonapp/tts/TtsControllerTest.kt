package com.kimi.englishlessonapp.tts

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TtsControllerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val englishVoice = TtsVoiceInfo(
        name = "en-offline",
        language = "en",
        isNetworkConnectionRequired = false,
        quality = 300,
        features = setOf(TtsVoiceInfo.FEATURE_EMBEDDED_SYNTHESIS),
    )

    private val secondVoice = TtsVoiceInfo(
        name = "en-offline-2",
        language = "en",
        isNetworkConnectionRequired = false,
        quality = 200,
        features = setOf(TtsVoiceInfo.FEATURE_EMBEDDED_SYNTHESIS),
    )

    private lateinit var primary: File
    private lateinit var external: File
    private lateinit var cache: TtsCacheStore
    private lateinit var engine: FakeEngine
    private lateinit var player: FakePlayer

    @Before
    fun setUp() {
        primary = File(tmp.root, "cache/tts")
        external = File(tmp.root, "external/tts")
        cache = TtsCacheStore(primary, external)
        engine = FakeEngine(listOf(englishVoice))
        player = FakePlayer()
    }

    private fun controller() = TtsController(engine, player, cache).also { it.onEngineReady(true) }

    @Test
    fun doesNothingBeforeTheEngineIsReady() {
        val controller = TtsController(engine, player, cache)

        controller.play("Dzień dobry")

        assertTrue(engine.synthesizedFiles.isEmpty())
        assertTrue(player.played.isEmpty())
        assertEquals(TtsStatus.NOT_INITIALIZED, controller.state.value.status)
    }

    @Test
    fun playsTheCachedClipWithoutSynthesizing() {
        val text = "Dzień dobry"
        val fileName = TtsCacheKey.fileName(englishVoice.name, 1.0f, 1.0f, text)
        primary.mkdirs()
        val cached = File(primary, fileName).apply { writeBytes(byteArrayOf(1)) }
        val controller = controller()

        controller.play(text)

        assertEquals(listOf(cached), player.played)
        assertTrue(engine.synthesizedFiles.isEmpty())
    }

    @Test
    fun synthesizesIntoThePrimaryCacheOnAMissThenPlaysIt() {
        val controller = controller()

        controller.play("Dzień dobry")

        assertEquals(1, engine.synthesizedFiles.size)
        assertEquals(primary, engine.synthesizedFiles.single().parentFile)
        assertEquals(engine.synthesizedFiles, player.played)
    }

    @Test
    fun fallsBackToTheExternalDirectoryWhenThePrimaryWriteFails() {
        engine.synthesizeDecision = { file -> file.parentFile != primary }
        val controller = controller()

        controller.play("Dzień dobry")

        assertEquals(2, engine.synthesizedFiles.size)
        assertEquals(external, engine.synthesizedFiles.last().parentFile)
        assertEquals(listOf(engine.synthesizedFiles.last()), player.played)
    }

    @Test
    fun fallsBackToLiveSynthesisWhenEveryDirectoryFails() {
        engine.synthesizeDecision = { false }
        val controller = controller()

        controller.play("Dzień dobry")

        assertEquals(1, engine.spoken.size)
        assertEquals("Dzień dobry", engine.spoken.single().text)
        assertTrue(player.played.isEmpty())
    }

    @Test
    fun fallsBackToLiveSynthesisWhenACachedClipWillNotPlay() {
        val text = "Dzień dobry"
        val fileName = TtsCacheKey.fileName(englishVoice.name, 1.0f, 1.0f, text)
        primary.mkdirs()
        File(primary, fileName).writeBytes(byteArrayOf(1))
        player.failPlayback = true
        val controller = controller()

        controller.play(text)

        assertEquals(1, engine.spoken.size)
    }

    @Test
    fun deletesACachedClipThatFailsToPlaySoItIsNotRetried() {
        val text = "Dzień dobry"
        val fileName = TtsCacheKey.fileName(englishVoice.name, 1.0f, 1.0f, text)
        primary.mkdirs()
        val bad = File(primary, fileName).apply { writeBytes(byteArrayOf(1)) }
        player.failPlayback = true
        val controller = controller()

        controller.play(text)

        assertFalse(bad.exists())
        assertEquals(1, engine.spoken.size)
        assertTrue(engine.synthesizedFiles.isEmpty())

        controller.play(text)

        assertEquals(1, engine.synthesizedFiles.size)
        assertEquals(2, engine.spoken.size)
    }

    @Test
    fun slowUsesTheSlowRateAndItsOwnCacheFile() {
        val text = "Dzień dobry"
        val controller = controller()
        controller.setSlow(true)

        controller.play(text)

        assertEquals(listOf(0.75f), engine.synthesizedRates)
        val slowFile = engine.synthesizedFiles.single()
        assertTrue(slowFile.name != TtsCacheKey.fileName(englishVoice.name, 1.0f, 1.0f, text))
        assertTrue(slowFile.name == TtsCacheKey.fileName(englishVoice.name, 0.75f, 1.0f, text))

        controller.play(text)
        assertEquals(1, engine.synthesizedFiles.size)
        assertEquals(2, player.played.size)
    }

    @Test
    fun slowPlaybackNeverUsesAddSpeech() {
        val controller = controller()
        controller.setSlow(true)

        controller.play("Dzień dobry")

        assertTrue(engine.addedSpeech.isEmpty())
        assertEquals(listOf(0.75f), engine.synthesizedRates)
    }

    @Test
    fun retriesTheNextOfflineVoiceWhenTheTopVoiceFailsToSynthesize() {
        val text = "Dzień dobry"
        val betterFile = TtsCacheKey.fileName(englishVoice.name, 1.0f, 1.0f, text)
        val worseFile = TtsCacheKey.fileName(secondVoice.name, 1.0f, 1.0f, text)
        engine = FakeEngine(listOf(englishVoice, secondVoice))
        engine.synthesizeDecision = { file -> file.name == worseFile }
        val controller = controller()

        controller.play(text)

        assertTrue(engine.synthesizedFiles.any { it.name == betterFile })
        assertTrue(engine.synthesizedFiles.any { it.name == worseFile })
        assertEquals(1, player.played.size)
        assertEquals(worseFile, player.played.single().name)
        assertTrue(engine.spoken.isEmpty())
    }

    @Test
    fun noOfflineEnglishVoiceDegradesWithoutSpeaking() {
        engine = FakeEngine(emptyList())
        val controller = controller()

        controller.play("Dzień dobry")

        assertEquals(TtsStatus.NO_ENGLISH_VOICE, controller.state.value.status)
        assertFalse(controller.state.value.status.canSpeak)
        assertTrue(engine.synthesizedFiles.isEmpty())
        assertTrue(engine.spoken.isEmpty())
    }

    @Test
    fun engineFailureMapsToError() {
        val controller = TtsController(engine, player, cache)

        controller.onEngineReady(false)

        assertEquals(TtsStatus.ERROR, controller.state.value.status)
    }

    private class FakeEngine(
        var voiceList: List<TtsVoiceInfo>,
        var synthesizeDecision: (File) -> Boolean = { true },
    ) : TtsSynthesizer {
        override var isInitialized: Boolean = true
        val synthesizedFiles = mutableListOf<File>()
        val synthesizedRates = mutableListOf<Float>()
        val spoken = mutableListOf<SpokenCall>()
        val addedSpeech = mutableListOf<Pair<String, File>>()

        override fun voices(): List<TtsVoiceInfo> = voiceList

        override fun synthesizeToFile(
            text: String,
            voiceName: String,
            rate: Float,
            pitch: Float,
            file: File,
            utteranceId: String,
            onDone: (Boolean) -> Unit,
        ) {
            synthesizedFiles += file
            synthesizedRates += rate
            if (synthesizeDecision(file)) {
                file.writeBytes(byteArrayOf(1))
                onDone(true)
            } else {
                onDone(false)
            }
        }

        override fun speak(text: String, voiceName: String, rate: Float, pitch: Float, utteranceId: String) {
            spoken += SpokenCall(text, voiceName, rate)
        }

        override fun addSpeech(text: String, voiceName: String, file: File) {
            addedSpeech += text to file
        }

        override fun stop() = Unit

        override fun shutdown() = Unit
    }

    private data class SpokenCall(val text: String, val voiceName: String, val rate: Float)

    private class FakePlayer : SpeechPlayer {
        val played = mutableListOf<File>()
        var failPlayback = false

        override fun play(file: File, onComplete: () -> Unit, onError: () -> Unit) {
            played += file
            if (failPlayback) onError() else onComplete()
        }

        override fun stop() = Unit

        override fun release() = Unit
    }
}
