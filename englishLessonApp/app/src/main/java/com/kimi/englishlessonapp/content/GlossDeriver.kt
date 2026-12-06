package com.kimi.englishlessonapp.content

import com.kimi.englishlessonapp.lesson.Lesson

/** Gloss derivation (SPEC `GlossEntity` derivation table). */
object GlossDeriver {
    fun derive(packId: String, lesson: Lesson): List<DerivedGloss> {
        val glosses = mutableListOf<DerivedGloss>()
        lesson.newWords.forEach { word ->
            glosses += DerivedGloss(
                packId = packId,
                lessonKey = lesson.lessonKey,
                glossKey = StableId.of(word.lemma),
                kind = GlossKind.WORD,
                body = word.gloss,
                freqRank = word.freqRank,
            )
        }
        glosses += DerivedGloss(
            packId = packId,
            lessonKey = lesson.lessonKey,
            glossKey = "grammar",
            kind = GlossKind.GRAMMAR,
            body = lesson.grammar.meaning,
            freqRank = null,
        )
        glosses += DerivedGloss(
            packId = packId,
            lessonKey = lesson.lessonKey,
            glossKey = "error-note",
            kind = GlossKind.ERROR_NOTE,
            body = lesson.teacher.errorNote,
            freqRank = null,
        )
        return glosses
    }
}
