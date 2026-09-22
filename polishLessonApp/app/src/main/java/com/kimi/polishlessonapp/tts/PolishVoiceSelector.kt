package com.kimi.polishlessonapp.tts

/** Outcome of offline Polish voice resolution. */
sealed interface VoiceSelection {
    data class Selected(val voice: TtsVoiceInfo) : VoiceSelection
    data object None : VoiceSelection
}

/**
 * Pure offline Polish voice resolution (SPEC "Audio / TTS", tightened rule):
 *
 * 1. require `locale.language == "pl"`;
 * 2. reject any voice advertising [TtsVoiceInfo.FEATURE_NETWORK_SYNTHESIS];
 * 3. reject any voice advertising [TtsVoiceInfo.FEATURE_NOT_INSTALLED] (listed but missing data);
 * 4. require `!isNetworkConnectionRequired`;
 * 5. prefer [TtsVoiceInfo.FEATURE_EMBEDDED_SYNTHESIS] and `!isNetworkConnectionRequired`,
 *    then the highest quality.
 *
 * A caller-supplied [preferredName] wins only when it survives the offline filter (a stale or
 * network-only preference must never be honoured over the offline rule).
 */
object PolishVoiceSelector {

    const val POLISH_LANGUAGE = "pl"

    fun select(voices: List<TtsVoiceInfo>, preferredName: String? = null): VoiceSelection {
        val best = usableOfflinePolish(voices, preferredName).firstOrNull() ?: return VoiceSelection.None
        return VoiceSelection.Selected(best)
    }

    /**
     * Every usable offline Polish voice, **best-first**, so a caller can retry the next-best voice
     * when synthesis with the current one fails (SPEC failure table: "falls back to another offline
     * voice or silent"). A [preferredName] that survives the offline filter is promoted to the front.
     */
    fun usableOfflinePolish(voices: List<TtsVoiceInfo>, preferredName: String? = null): List<TtsVoiceInfo> {
        val ordered = voices.filter(::isUsableOfflinePolish).sortedWith(bestFirst)
        if (ordered.isEmpty() || preferredName == null) return ordered
        val preferred = ordered.firstOrNull { it.name == preferredName } ?: return ordered
        return listOf(preferred) + ordered.filterNot { it.name == preferredName }
    }

    private fun isUsableOfflinePolish(voice: TtsVoiceInfo): Boolean =
        voice.language == POLISH_LANGUAGE &&
            !voice.isNetworkConnectionRequired &&
            TtsVoiceInfo.FEATURE_NETWORK_SYNTHESIS !in voice.features &&
            TtsVoiceInfo.FEATURE_NOT_INSTALLED !in voice.features

    private val bestFirst: Comparator<TtsVoiceInfo> =
        compareByDescending<TtsVoiceInfo> { TtsVoiceInfo.FEATURE_EMBEDDED_SYNTHESIS in it.features }
            .thenByDescending { it.quality }
            .thenByDescending { it.name }
}
