package com.kimi.englishlessonapp.tts

import com.kimi.englishlessonapp.lesson.GrammarExample
import com.kimi.englishlessonapp.lesson.NewWord
import com.kimi.englishlessonapp.lesson.StorySentence
import com.kimi.englishlessonapp.lesson.TalkLine

/**
 * A sentence-level clip: the English `audioText` to synthesize plus the bolded spans the author
 * marked in `speakable.speak` (used for shadowing emphasis / best-effort word highlight).
 *
 * Only the target language (English) is ever carried — Polish cues and glosses are deliberately unreachable here because
 * the accessors only read a lesson item's English field.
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
