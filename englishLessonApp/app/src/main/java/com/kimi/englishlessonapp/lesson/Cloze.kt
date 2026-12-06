package com.kimi.englishlessonapp.lesson

import java.util.Locale

/**
 * Pure fill-in-the-blank logic for the reader's interactive Practice/Speak blanks
 * (SPEC "Interactive practice"). No Android/Compose dependency, so it is unit-testable on the JVM.
 *
 * A `gap` Practice item's `prompt` contains one or more literal [BLANK] markers; the item's
 * `answer` holds the expected form(s). For a multi-blank item the authored answer separates each
 * blank's expected form with [ANSWER_DELIMITER] (positional).
 */
object Cloze {
    const val BLANK = "___"

    /**
     * Reserved multi-blank answer delimiter. A gap `answer` must not itself contain ` / ` —
     * hard authoring constraint (SPEC "Interactive practice").
     */
    private const val ANSWER_DELIMITER = " / "

    private val WHITESPACE = Regex("\\s+")

    /** Leading/trailing sentence punctuation ignored when comparing answers. */
    private val SENTENCE_PUNCTUATION = charArrayOf('.', ',', ';', '!', '?', '…')

    fun hasBlank(text: String): Boolean = text.contains(BLANK)

    /** Number of [BLANK] markers in [text]. */
    fun blankCount(text: String): Int = segments(text).size - 1

    /** Splits [text] around every [BLANK]; the result has `blankCount + 1` segments. */
    fun segments(text: String): List<String> = text.split(BLANK)

    /**
     * Splits a gap item's `answer` into one expected form per blank. Multi-blank answers are
     * authored with the ` / ` delimiter (positional); when the delimiter count does not match the
     * blank count the whole trimmed answer is returned, so a mismatch degrades to a single answer.
     * The delimiter is reserved: an expected form must not itself contain ` / `.
     */
    fun perBlankAnswers(answer: String, blankCount: Int): List<String> {
        val parts = answer.split(ANSWER_DELIMITER).map { it.trim() }.filter { it.isNotEmpty() }
        return when {
            blankCount <= 1 -> if (answer.isNotBlank()) listOf(answer.trim()) else emptyList()
            parts.size == blankCount -> parts
            else -> listOf(answer.trim()).filter { it.isNotEmpty() }
        }
    }

    /**
     * Normalise: trim, strip leading/trailing sentence punctuation (`.,;!?…`), collapse internal
     * whitespace, case-fold (locale-insensitive). Internal punctuation is preserved.
     */
    fun normalize(text: String): String {
        val noEdgePunctuation = text.trim().trimEnd(*SENTENCE_PUNCTUATION).trimStart(*SENTENCE_PUNCTUATION)
        return noEdgePunctuation.replace(WHITESPACE, " ").trim().lowercase(Locale.ROOT)
    }

    /** Strips diacritics for the "close" comparison (kept for the shared content pipeline). */
    fun stripDiacritics(text: String): String {
        val out = StringBuilder(text.length)
        for (ch in text) out.append(DIACRITICS[ch] ?: ch)
        return out.toString()
    }

    /**
     * Compares a typed answer with the expected form. Exact (after [normalize]) wins; a typed answer
     * that differs only by diacritics is [ClozeResult.CLOSE]; anything else is [ClozeResult.INCORRECT].
     */
    fun check(typed: String, expected: String): ClozeResult {
        val typedNorm = normalize(typed)
        val expectedNorm = normalize(expected)
        if (typedNorm.isEmpty()) return ClozeResult.INCORRECT
        if (typedNorm == expectedNorm) return ClozeResult.CORRECT
        if (stripDiacritics(typedNorm) == stripDiacritics(expectedNorm)) return ClozeResult.CLOSE
        return ClozeResult.INCORRECT
    }

    /**
     * Compares a reconstructed Speak sentence with the item's `model`. A Speak `text` may carry a
     * leading instruction/gloss (e.g. `Two things from a real shop: Poproszę ___ i ___ .`) while
     * `model` is only the filled-in sentence, so an exact match is a **suffix** match after
     * [normalize]; a diacritic-only suffix difference is [ClozeResult.CLOSE].
     */
    fun checkSentence(typed: String, model: String): ClozeResult {
        val typedNorm = normalize(typed)
        val modelNorm = normalize(model)
        if (modelNorm.isEmpty()) return ClozeResult.INCORRECT
        if (typedNorm.endsWith(modelNorm)) return ClozeResult.CORRECT
        if (stripDiacritics(typedNorm).endsWith(stripDiacritics(modelNorm))) return ClozeResult.CLOSE
        return ClozeResult.INCORRECT
    }

    private val DIACRITICS = mapOf(
        'ą' to 'a', 'ć' to 'c', 'ę' to 'e', 'ł' to 'l', 'ń' to 'n',
        'ó' to 'o', 'ś' to 's', 'ź' to 'z', 'ż' to 'z',
        'Ą' to 'a', 'Ć' to 'c', 'Ę' to 'e', 'Ł' to 'l', 'Ń' to 'n',
        'Ó' to 'o', 'Ś' to 's', 'Ź' to 'z', 'Ż' to 'z',
    )
}

/** Outcome of checking one typed blank against its expected form. */
enum class ClozeResult { CORRECT, CLOSE, INCORRECT }
