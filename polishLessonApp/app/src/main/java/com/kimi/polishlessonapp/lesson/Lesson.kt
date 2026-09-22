package com.kimi.polishlessonapp.lesson

import com.kimi.polishlessonapp.content.CardType

/** CEFR level enum; JSON tokens are `A0 | A1 | A1+ | A2 | B1` (SPEC level enum). */
enum class Level(val token: String) {
    A0("A0"),
    A1("A1"),
    A1_PLUS("A1+"),
    A2("A2"),
    B1("B1"),
    ;

    companion object {
        fun fromToken(token: String): Level? = entries.firstOrNull { it.token == token }
    }
}

/** Grammatical case token from the lesson JSON (`NOM … VOC` or null). */
enum class GrammaticalCase { NOM, ACC, GEN, LOC, INSTR, DAT, VOC }

enum class Speaker(val token: String) {
    HUSBAND("Mąż"),
    WIFE("Żona"),
    ;

    companion object {
        fun fromToken(token: String): Speaker? = entries.firstOrNull { it.token == token }
    }
}

enum class PracticeType(val token: String) {
    GAP("gap"),
    CHOOSE("choose"),
    FIX("fix"),
    ORDER("order"),
    OPEN("open"),
    ;

    companion object {
        fun fromToken(token: String): PracticeType? = entries.firstOrNull { it.token == token }
    }
}

data class Speakable(val speak: List<String>)

data class GrammarJob(
    val id: String,
    val pattern: String,
    val name: String,
    val case: GrammaticalCase?,
)

data class NewWord(
    val lemma: String,
    val gloss: String,
    val surface: String?,
    val pos: String?,
    val gender: String?,
    val freqRank: Int?,
    val review: Boolean = false,
)

data class Pronunciation(val word: String, val respelling: String)

data class Teacher(
    val scene: String,
    val doNot: List<String>,
    val pronunciation: List<Pronunciation>,
    val errorNote: String,
    val notes: List<String>,
)

data class WarmUp(val pl: String, val gloss: String?, val cue: String?)

data class StorySentence(
    val pl: String,
    val en: String?,
    val pattern: Boolean,
    val speakable: Speakable?,
)

data class Story(val sentences: List<StorySentence>)

data class CircleItem(val pl: String, val answer: Boolean)

data class TalkLine(
    val speaker: Speaker,
    val pl: String,
    val en: String?,
    val speakable: Speakable?,
)

data class GrammarExample(
    val pl: String,
    val gloss: String?,
    val speakable: Speakable?,
)

data class Grammar(
    val meaning: String,
    val form: List<String>,
    val enToPl: String,
    val examples: List<GrammarExample>,
)

data class PracticeItem(
    val type: PracticeType,
    val prompt: String,
    val options: List<String>?,
    val answer: String?,
    val open: Boolean,
)

/** A Speak-section line: the authored `text` (blanks kept) plus an optional filled-in `model`. */
data class SpeakLine(val text: String, val model: String?)

data class Close(val ruleEn: String, val homework: String)

data class AuthoredCard(
    val type: CardType,
    val prompt: String,
    val answer: String,
    val audioText: String?,
    val sourceId: String?,
)

/** Typed, fully-validated lesson (SPEC "Lesson JSON schema"). */
data class Lesson(
    val schemaVersion: Int,
    val lessonKey: String,
    val number: Int,
    val title: String,
    val titleEn: String?,
    val level: Level,
    val block: Int,
    val cefrBlock: String?,
    val timeMinutes: Int?,
    val grammarJob: GrammarJob,
    val newWords: List<NewWord>,
    val recycle: List<String>,
    val teacher: Teacher,
    val warmUp: List<WarmUp>,
    val story: Story,
    val circle: List<CircleItem>,
    val talk: List<TalkLine>,
    val gloss: String?,
    val grammar: Grammar,
    val practice: List<PracticeItem>,
    val speak: List<SpeakLine>,
    val close: Close,
    val cards: List<AuthoredCard>,
)
