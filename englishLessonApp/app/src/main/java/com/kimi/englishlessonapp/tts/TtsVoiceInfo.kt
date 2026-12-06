package com.kimi.englishlessonapp.tts

/**
 * A pure-JVM description of a TTS engine voice (SPEC "Audio / TTS").
 *
 * The Android `android.speech.tts.Voice` is mapped into this shape so voice selection stays a
 * pure function and can be unit-tested without an emulator. [features] carries the engine feature
 * strings (`android.speech.tts.TextToSpeech.Engine.KEY_FEATURE_*`).
 */
data class TtsVoiceInfo(
    val name: String,
    val language: String,
    val isNetworkConnectionRequired: Boolean,
    val quality: Int,
    val features: Set<String> = emptySet(),
) {
    companion object {
        /** `android.speech.tts.TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS`. */
        const val FEATURE_NETWORK_SYNTHESIS = "networkTts"

        /** `android.speech.tts.TextToSpeech.Engine.KEY_FEATURE_EMBEDDED_SYNTHESIS`. */
        const val FEATURE_EMBEDDED_SYNTHESIS = "embeddedTts"

        /** `android.speech.tts.TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED`. */
        const val FEATURE_NOT_INSTALLED = "notInstalled"
    }
}
