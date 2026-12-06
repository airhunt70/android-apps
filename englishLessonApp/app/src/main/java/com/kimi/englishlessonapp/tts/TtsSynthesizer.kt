package com.kimi.englishlessonapp.tts

import java.io.File

/**
 * Thin seam over `android.speech.tts.TextToSpeech`. The framework adapter
 * (`AndroidTtsEngine`) is the only implementation; a fake is used in JVM tests. Voices are
 * described by the pure [TtsVoiceInfo].
 */
interface TtsSynthesizer {
    val isInitialized: Boolean

    fun voices(): List<TtsVoiceInfo>

    /**
     * Synthesize [text] with [voiceName] into [file]. Completion is reported through [onDone]
     * (`true` = file written and usable). The engine process writes the file, so a `false`
     * outcome includes the cross-process "cannot write/read cache" case the controller recovers
     * from by trying the next directory or live synthesis.
     */
    fun synthesizeToFile(
        text: String,
        voiceName: String,
        rate: Float,
        pitch: Float,
        file: File,
        utteranceId: String,
        onDone: (Boolean) -> Unit,
    )

    /** Live synthesis straight to the audio sink (no cache). Used as the final fallback. */
    fun speak(text: String, voiceName: String, rate: Float, pitch: Float, utteranceId: String)

    /** Optional `addSpeech` fast path; **not wired in v1**. If ever enabled, callers must restrict it to the default `(voice, 1.0×)`. */
    fun addSpeech(text: String, voiceName: String, file: File)

    fun stop()

    fun shutdown()
}
