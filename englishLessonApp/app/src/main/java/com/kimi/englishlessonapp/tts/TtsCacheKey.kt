package com.kimi.englishlessonapp.tts

import java.security.MessageDigest

/**
 * Cache key for a synthesized clip, keyed by the **full tuple** `(voiceName, rate, pitch, text)`
 * (SPEC "Pre-synthesis + cache"). The 0.75× slow variant therefore has its own file and can never
 * collide with the default `1.0×` clip.
 */
object TtsCacheKey {

    fun of(voiceName: String, rate: Float, pitch: Float, text: String): String =
        sha256Hex("$voiceName|$rate|$pitch|$text")

    /** File name (without directory) for a cached clip. */
    fun fileName(voiceName: String, rate: Float, pitch: Float, text: String): String =
        "${of(voiceName, rate, pitch, text)}.wav"

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }
}
