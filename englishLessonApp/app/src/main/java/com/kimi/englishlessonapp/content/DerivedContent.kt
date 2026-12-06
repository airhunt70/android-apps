package com.kimi.englishlessonapp.content

/** A card produced by [CardDeriver] before it is written to Room. */
data class DerivedCard(
    val cardKey: String,
    val packId: String,
    val lessonKey: String,
    val type: CardType,
    val prompt: String,
    val answer: String,
    val audioText: String?,
    val stableId: String,
    val ordinal: Int,
)

/** A gloss produced by [GlossDeriver] before it is written to Room. */
data class DerivedGloss(
    val packId: String,
    val lessonKey: String,
    val glossKey: String,
    val kind: GlossKind,
    val body: String,
    val freqRank: Int?,
)

class DuplicateCardException(
    val lessonKey: String,
    val type: CardType,
    val stableId: String,
) : Exception("Duplicate card for ($type, $stableId) in lesson $lessonKey")
