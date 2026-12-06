package com.kimi.englishlessonapp.content

/**
 * Card kinds (SPEC "Card types"). [key] is the segment embedded in `cardKey` and the persisted
 * Room value, so it must stay stable.
 */
enum class CardType(val key: String) {
    RECOGNITION("recognition"),
    PRODUCTION("production"),
    SENTENCE_CLOZE("sentence-cloze"),
    AUDIO_FIRST("audio-first"),
    ;

    companion object {
        fun fromKey(key: String): CardType? = entries.firstOrNull { it.key == key }
    }
}
