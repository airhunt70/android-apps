package com.kimi.englishlessonapp.tts

/**
 * Explicit TTS availability state shown to the reader (SPEC "Audio / TTS" graceful degradation).
 *
 * - [READY]: engine initialized and an offline English voice was selected.
 * - [NO_ENGLISH_VOICE]: engine is up but no usable offline English voice exists — silent, with a
 *   notice and a deep link to the system TTS settings.
 * - [NOT_INITIALIZED]: engine init has not completed yet.
 * - [ERROR]: engine init failed or the engine threw.
 */
enum class TtsStatus {
    NOT_INITIALIZED,
    READY,
    NO_ENGLISH_VOICE,
    ERROR,
    ;

    /** True only when audio may be attempted. Never blasts audio from a non-READY state. */
    val canSpeak: Boolean get() = this == READY
}

/** Engine initialization outcome feeding the status mapping. */
enum class TtsInitOutcome { PENDING, SUCCESS, FAILURE }

/** Pure status mapping from engine init outcome + voice selection. */
object TtsStatusEvaluator {
    fun evaluate(outcome: TtsInitOutcome, selection: VoiceSelection): TtsStatus = when (outcome) {
        TtsInitOutcome.PENDING -> TtsStatus.NOT_INITIALIZED
        TtsInitOutcome.FAILURE -> TtsStatus.ERROR
        TtsInitOutcome.SUCCESS ->
            if (selection is VoiceSelection.Selected) TtsStatus.READY else TtsStatus.NO_ENGLISH_VOICE
    }
}
