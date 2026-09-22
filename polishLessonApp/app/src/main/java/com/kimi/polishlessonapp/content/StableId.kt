package com.kimi.polishlessonapp.content

import java.security.MessageDigest
import java.util.Locale

/**
 * Stable card/gloss identifiers (SPEC "Stable keys").
 *
 * `stableId` is the authored `sourceId` when present, otherwise `sha1(normalized source text)`.
 * Normalization = trim, collapse internal whitespace, lowercase; **Polish diacritics are kept**
 * because they are content.
 */
object StableId {
    private val WHITESPACE = Regex("\\s+")

    fun normalize(text: String): String = text.trim().replace(WHITESPACE, " ").lowercase(Locale.ROOT)

    fun of(text: String): String = sha1(normalize(text))

    fun sha1(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        val builder = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val value = byte.toInt() and 0xFF
            builder.append(HEX[value ushr 4])
            builder.append(HEX[value and 0x0F])
        }
        return builder.toString()
    }

    private const val HEX = "0123456789abcdef"
}
