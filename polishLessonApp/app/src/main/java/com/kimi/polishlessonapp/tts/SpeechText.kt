package com.kimi.polishlessonapp.tts

import com.kimi.polishlessonapp.lesson.GrammarExample
import com.kimi.polishlessonapp.lesson.NewWord
import com.kimi.polishlessonapp.lesson.StorySentence
import com.kimi.polishlessonapp.lesson.TalkLine

/**
 * A sentence-level clip: the Polish `audioText` to synthesize plus the bolded spans the author
 * marked in `speakable.speak` (used for shadowing emphasis / best-effort word highlight).
 *
 * Only Polish is ever carried — English cues and glosses are deliberately unreachable here because
 * the accessors only read a lesson item's Polish field.
 */
data class SpeechClip(
    val audioText: String,
    val emphasis: List<String> = emptyList(),
) {
    val hasEmphasis: Boolean get() = emphasis.isNotEmpty()
}

/** Derives sentence-level [SpeechClip]s from parsed lesson items (SPEC "Deck extras"). */
object SpeechText {

    fun storySentence(sentence: StorySentence): SpeechClip =
        SpeechClip(audioText = sentence.pl, emphasis = sentence.speakable?.speak.orEmpty())

    fun talkLine(line: TalkLine): SpeechClip =
        SpeechClip(audioText = line.pl, emphasis = line.speakable?.speak.orEmpty())

    fun grammarExample(example: GrammarExample): SpeechClip =
        SpeechClip(audioText = example.pl, emphasis = example.speakable?.speak.orEmpty())

    fun newWord(word: NewWord): SpeechClip =
        SpeechClip(audioText = word.surface ?: word.lemma)
}
