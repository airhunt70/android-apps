package com.kimi.englishlessonapp.ui.review

import com.kimi.englishlessonapp.content.CardType
import com.kimi.englishlessonapp.prefs.UserPreferences
import com.kimi.englishlessonapp.tts.AudioPlacement
import com.kimi.englishlessonapp.tts.AudioSurface

/**
 * What the review card renderer should show, independent of Compose so it is JVM-testable.
 *
 * Audio placement comes from [AudioPlacement]: the answer side carries audio for text cards, while
 * an audio-first card auto-plays on the front and hides its text until the learner taps.
 */
data class CardViewState(
    val frontText: String,
    val frontTextHidden: Boolean,
    val answerText: String,
    val autoPlayAudio: Boolean,
    val frontAudioText: String?,
    val answerAudioText: String?,
)

object CardView {
    fun of(
        type: CardType,
        prompt: String,
        answer: String,
        audioText: String?,
        revealed: Boolean,
    ): CardViewState {
        val audioFirst = AudioPlacement.surfaceFor(type) == AudioSurface.AUDIO_FIRST_FRONT
        return CardViewState(
            frontText = if (audioFirst) answer else prompt,
            frontTextHidden = AudioPlacement.hidesFrontTextUntilTap(type) && !revealed,
            answerText = answer,
            autoPlayAudio = AudioPlacement.shouldAutoPlay(type),
            frontAudioText = if (audioFirst) audioText else null,
            answerAudioText = if (audioFirst) null else audioText,
        )
    }
}

/** Role gate for teacher-only surfaces (answer keys, teacher notes, leech management). */
object ReviewAccess {
    fun canSeeTeacherContent(role: String): Boolean = role == UserPreferences.ROLE_TEACHER
}
