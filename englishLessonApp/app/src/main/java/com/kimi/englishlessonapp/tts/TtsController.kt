package com.kimi.englishlessonapp.tts

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Observable audio state the reader renders. */
data class TtsUiState(
    val status: TtsStatus = TtsStatus.NOT_INITIALIZED,
    val slow: Boolean = false,
    val voiceName: String? = null,
)

/**
 * Orchestrates offline English audio: pre-synthesis into the cache, cache-or-live playback, replay
 * and the 0.75× slow toggle.
 *
 * Pure JVM (depends only on the [TtsSynthesizer]/[SpeechPlayer] seams and `java.io.File`) so the
 * whole path — init, degrade, replay, slow, directory fallback, live fallback — is unit-testable.
 *
 * Fallback chain per clip (SPEC "TTS cache location"): cached file -> synthesize into
 * `cacheDir/tts/` -> synthesize into `getExternalFilesDir(...)` -> live synthesis. If a cached file
 * turns out unreadable by `MediaPlayer`, the bad cache entry is **deleted** before playback falls
 * back to live synthesis, so a corrupt/partial file is never retried forever.
 *
 * When synthesis fails for every directory, the controller **retries the next-best offline English
 * voice** (SPEC failure table: "falls back to another offline voice or silent"); only when no voice
 * remains does it fall back to live synthesis. Network/non-English voices are never used.
 *
 * `addSpeech` is **not wired in v1** (reserved/optional): no runtime path registers a text-only
 * mapping, so the slow 0.75× clip always uses its own full-tuple cache file or live synthesis and
 * can never be served by a default `(voice, 1.0×)` entry.
 */
class TtsController(
    private val engine: TtsSynthesizer,
    private val player: SpeechPlayer,
    private val cache: TtsCacheStore,
    initialSlowRate: Float = DEFAULT_SLOW_RATE,
    private val pitch: Float = DEFAULT_PITCH,
) {
    var slowRate: Float = initialSlowRate
        private set
    private val _state = MutableStateFlow(TtsUiState())
    val state: StateFlow<TtsUiState> = _state.asStateFlow()

    private var outcome = TtsInitOutcome.PENDING
    private var preferredVoiceName: String? = null
    private var voiceCandidates: List<TtsVoiceInfo> = emptyList()
    private val selectedVoice: TtsVoiceInfo? get() = voiceCandidates.firstOrNull()
    private val utteranceCounter = java.util.concurrent.atomic.AtomicInteger(0)

    fun onEngineReady(success: Boolean) {
        outcome = if (success) TtsInitOutcome.SUCCESS else TtsInitOutcome.FAILURE
        refreshVoice()
    }

    fun onEngineError() {
        outcome = TtsInitOutcome.FAILURE
        refreshVoice()
    }

    /** Stored `preferredVoice`; a stale/network-only preference is ignored by the selector. */
    fun setPreferredVoice(name: String?) {
        preferredVoiceName = name
        if (outcome == TtsInitOutcome.SUCCESS) refreshVoice()
    }

    fun setSlow(enabled: Boolean) {
        _state.update { it.copy(slow = enabled) }
    }

    /** Tracks the persisted `slowRate` default (SPEC default 0.75×). */
    fun setSlowRate(rate: Float) {
        slowRate = rate
    }

    fun play(text: String) {
        if (!_state.value.status.canSpeak || text.isBlank()) return
        val candidates = voiceCandidates
        if (candidates.isEmpty()) return
        playVoice(text, rateFor(_state.value.slow), candidates, voiceIndex = 0)
    }

    fun stop() {
        player.stop()
    }

    /**
     * Cache-or-synthesize [text] with the offline voice at [voiceIndex]. When every directory fails
     * for that voice the next-best offline voice is tried; the last voice falls back to live.
     */
    private fun playVoice(
        text: String,
        rate: Float,
        candidates: List<TtsVoiceInfo>,
        voiceIndex: Int,
    ) {
        if (voiceIndex >= candidates.size) return
        val voice = candidates[voiceIndex]
        val request = SpeechRequest(text = text, voiceName = voice.name, rate = rate)
        val fileName = TtsCacheKey.fileName(voice.name, rate, pitch, text)
        cache.find(fileName)?.let { cached ->
            playFile(cached, request, fileName)
            return
        }
        synthesizeAndPlay(request, fileName, cache.writeCandidates(), dirIndex = 0, candidates, voiceIndex)
    }

    private fun synthesizeAndPlay(
        request: SpeechRequest,
        fileName: String,
        dirs: List<File>,
        dirIndex: Int,
        candidates: List<TtsVoiceInfo>,
        voiceIndex: Int,
    ) {
        if (dirIndex >= dirs.size) {
            if (voiceIndex + 1 < candidates.size) {
                playVoice(request.text, request.rate, candidates, voiceIndex + 1)
            } else {
                speakLive(request)
            }
            return
        }
        val file = cache.fileIn(dirs[dirIndex], fileName)
        engine.synthesizeToFile(
            text = request.text,
            voiceName = request.voiceName,
            rate = request.rate,
            pitch = pitch,
            file = file,
            utteranceId = nextUtteranceId(),
        ) { ok ->
            if (ok && file.isFile && file.length() > 0L) {
                cache.prune()
                playFile(file, request, fileName)
            } else {
                synthesizeAndPlay(request, fileName, dirs, dirIndex + 1, candidates, voiceIndex)
            }
        }
    }

    private fun playFile(file: File, request: SpeechRequest, fileName: String) {
        player.play(
            file = file,
            onComplete = {},
            onError = {
                cache.delete(fileName)
                speakLive(request)
            },
        )
    }

    private fun speakLive(request: SpeechRequest) {
        engine.speak(
            text = request.text,
            voiceName = request.voiceName,
            rate = request.rate,
            pitch = pitch,
            utteranceId = nextUtteranceId(),
        )
    }

    private fun refreshVoice() {
        voiceCandidates = if (outcome == TtsInitOutcome.SUCCESS) {
            EnglishVoiceSelector.usableOfflineEnglish(engine.voices(), preferredVoiceName)
        } else {
            emptyList()
        }
        _state.update {
            it.copy(
                status = TtsStatusEvaluator.evaluate(outcome, selection()),
                voiceName = selectedVoice?.name,
            )
        }
    }

    private fun selection(): VoiceSelection =
        selectedVoice?.let { VoiceSelection.Selected(it) } ?: VoiceSelection.None

    private fun rateFor(slow: Boolean): Float = if (slow) slowRate else DEFAULT_RATE

    private fun nextUtteranceId(): String = "pl-${utteranceCounter.getAndIncrement()}"

    private data class SpeechRequest(val text: String, val voiceName: String, val rate: Float)

    companion object {
        const val DEFAULT_RATE = 1.0f
        const val DEFAULT_SLOW_RATE = 0.75f
        const val DEFAULT_PITCH = 1.0f
    }
}
