package com.kimi.englishlessonapp.content

import com.kimi.englishlessonapp.lesson.AuthoredCard
import com.kimi.englishlessonapp.lesson.GrammarExample
import com.kimi.englishlessonapp.lesson.Lesson
import com.kimi.englishlessonapp.lesson.NewWord

/**
 * Pure offline card derivation (SPEC "Card derivation"). `practice` is **not** a card source.
 *
 * - `newWords[]` -> recognition (PL->EN) and production (EN->PL), one pair per word.
 * - `grammar.examples[]` -> recognition; production only for a single canonical target.
 * - `story.sentences[]` / `talk[].pl` -> sentence-cloze, at most one cloze per new word per lesson.
 * - `talk[]` -> audio-first, in addition to any cloze.
 *
 * Recognition and production from the same item share a `stableId` and differ by `type`; any other
 * duplicate `(type, stableId)` within the lesson is rejected ([DuplicateCardException]).
 */
object CardDeriver {

    fun derive(packId: String, lesson: Lesson): List<DerivedCard> {
        val builder = Builder(packId, lesson)
        if (lesson.cards.isNotEmpty()) {
            builder.fromAuthored(lesson.cards)
        } else {
            builder.fromNewWords(lesson.newWords)
            builder.fromGrammarExamples(lesson.grammar.examples)
            builder.fromStoryAndTalk(lesson)
        }
        return builder.build()
    }

    private class Builder(private val packId: String, private val lesson: Lesson) {
        private val lessonKey = lesson.lessonKey
        private val cards = mutableListOf<DerivedCard>()
        private val seen = mutableSetOf<Pair<CardType, String>>()
        private val clozeWordsUsed = mutableSetOf<String>()
        private var ordinal = 0

        fun fromAuthored(authored: List<AuthoredCard>) {
            authored.forEach { card ->
                val stableId = card.sourceId?.let { StableId.normalize(it) } ?: StableId.of(card.prompt)
                emit(card.type, card.prompt, card.answer, card.audioText, stableId)
            }
        }

        fun fromNewWords(newWords: List<NewWord>) {
            newWords.forEach { word ->
                val stableId = StableId.of(word.lemma)
                val surface = word.surface ?: word.lemma
                emit(CardType.RECOGNITION, prompt = surface, answer = word.gloss, audioText = surface, stableId = stableId)
                emit(CardType.PRODUCTION, prompt = word.gloss, answer = surface, audioText = surface, stableId = stableId)
            }
        }

        fun fromGrammarExamples(examples: List<GrammarExample>) {
            examples.forEach { example ->
                val stableId = StableId.of(example.pl)
                val gloss = example.gloss ?: return@forEach
                emit(CardType.RECOGNITION, prompt = example.pl, answer = gloss, audioText = example.pl, stableId = stableId)
                if (hasSingleCanonicalTarget(example)) {
                    val target = example.speakable!!.speak.single()
                    emit(CardType.PRODUCTION, prompt = gloss, answer = target, audioText = target, stableId = stableId)
                }
            }
        }

        fun fromStoryAndTalk(lesson: Lesson) {
            val targets = lesson.newWords.map { it.surface ?: it.lemma }
            lesson.story.sentences.forEach { sentence ->
                val cloze = buildCloze(sentence.pl, targets) ?: return@forEach
                emit(
                    CardType.SENTENCE_CLOZE,
                    prompt = cloze.prompt,
                    answer = cloze.answer,
                    audioText = sentence.pl,
                    stableId = StableId.of(sentence.pl),
                )
            }
            lesson.talk.forEach { line ->
                buildCloze(line.pl, targets)?.let { cloze ->
                    emit(
                        CardType.SENTENCE_CLOZE,
                        prompt = cloze.prompt,
                        answer = cloze.answer,
                        audioText = line.pl,
                        stableId = StableId.of(line.pl),
                    )
                }
                emit(
                    CardType.AUDIO_FIRST,
                    prompt = "",
                    answer = line.pl,
                    audioText = line.pl,
                    stableId = StableId.of(line.pl),
                )
            }
        }

        private fun emit(
            type: CardType,
            prompt: String,
            answer: String,
            audioText: String?,
            stableId: String,
        ) {
            val marker = type to stableId
            if (!seen.add(marker)) {
                throw DuplicateCardException(lessonKey, type, stableId)
            }
            cards += DerivedCard(
                cardKey = "$packId/$lessonKey/${type.key}/$stableId",
                packId = packId,
                lessonKey = lessonKey,
                type = type,
                prompt = prompt,
                answer = answer,
                audioText = audioText,
                stableId = stableId,
                ordinal = ordinal++,
            )
        }

        private fun buildCloze(sentence: String, targets: List<String>): Cloze? {
            for (target in targets) {
                val stableId = StableId.of(target)
                if (stableId in clozeWordsUsed) continue
                val index = indexOfWholeWord(sentence, target) ?: continue
                clozeWordsUsed += stableId
                val prompt = sentence.substring(0, index) + CLOZE_BLANK + sentence.substring(index + target.length)
                return Cloze(prompt = prompt, answer = sentence.substring(index, index + target.length))
            }
            return null
        }

        /** Case-insensitive whole-word match that tolerates punctuation but not diacritic-less matches. */
        private fun indexOfWholeWord(haystack: String, needle: String): Int? {
            if (needle.isEmpty()) return null
            var from = 0
            while (from <= haystack.length - needle.length) {
                val index = haystack.indexOf(needle, from, ignoreCase = true)
                if (index < 0) return null
                val before = index == 0 || !haystack[index - 1].isLetter()
                val afterIndex = index + needle.length
                val after = afterIndex >= haystack.length || !haystack[afterIndex].isLetter()
                if (before && after) return index
                from = index + 1
            }
            return null
        }

        fun build(): List<DerivedCard> = cards.toList()
    }

    /** A grammar example has a single canonical target only when `speakable.speak` has one span. */
    private fun hasSingleCanonicalTarget(example: GrammarExample): Boolean =
        example.speakable?.speak?.size == 1

    private data class Cloze(val prompt: String, val answer: String)

    private const val CLOZE_BLANK = "___"
}
