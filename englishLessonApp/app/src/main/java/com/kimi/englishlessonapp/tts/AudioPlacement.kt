package com.kimi.englishlessonapp.tts

import com.kimi.englishlessonapp.content.CardType

/** Where audio belongs for a card (SPEC "Audio / TTS" placement table). */
enum class AudioSurface {
    /** Audio lives on the answer/reveal side; the front is text. Never auto-plays on the front. */
    ANSWER,

    /** `audio-first`/listening: audio is the prompt and plays on the front; text is hidden until tap. */
    AUDIO_FIRST_FRONT,
}

/**
 * Per-card-type audio placement. This is the single source of truth for Phase 4's card renderer;
 * the Phase 2 reader only borrows [shouldAutoPlay] to avoid blasting audio on front surfaces.
 */
object AudioPlacement {

    fun surfaceFor(type: CardType): AudioSurface = when (type) {
        CardType.AUDIO_FIRST -> AudioSurface.AUDIO_FIRST_FRONT
        CardType.RECOGNITION, CardType.PRODUCTION, CardType.SENTENCE_CLOZE -> AudioSurface.ANSWER
    }

    /** Only the explicit audio-first/listening exception plays without a tap. */
    fun shouldAutoPlay(type: CardType): Boolean = surfaceFor(type) == AudioSurface.AUDIO_FIRST_FRONT

    /** True when the card front must keep its text hidden until the learner taps. */
    fun hidesFrontTextUntilTap(type: CardType): Boolean = shouldAutoPlay(type)
}
