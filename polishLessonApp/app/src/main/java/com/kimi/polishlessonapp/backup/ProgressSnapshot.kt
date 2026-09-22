package com.kimi.polishlessonapp.backup

import com.kimi.polishlessonapp.data.local.overlay.LessonNote
import com.kimi.polishlessonapp.data.local.overlay.LessonProgress
import com.kimi.polishlessonapp.prefs.UserPreferences
import com.kimi.polishlessonapp.srs.CardState
import com.kimi.polishlessonapp.srs.ReviewLog

/**
 * The durable user state covered by a JSON progress backup (SPEC "Backup & portability"): the four
 * overlay tables plus the relevant preferences. Pack content is deliberately excluded — it is
 * re-derivable from the installed packs.
 *
 * [presentPreferenceKeys] records which preference keys the source file actually contained. A full
 * export ([ALL_PREFERENCE_KEYS]) replaces preferences verbatim on Override; a partial file only
 * overlays the keys it carries, so importing an older/pre-onboarding export cannot reset the local
 * role or `onboardingComplete` back to their defaults (F6).
 */
data class ProgressSnapshot(
    val cardStates: List<CardState>,
    val reviewLogs: List<ReviewLog>,
    val lessonProgress: List<LessonProgress>,
    val lessonNotes: List<LessonNote>,
    val preferences: UserPreferences,
    val presentPreferenceKeys: Set<String> = ALL_PREFERENCE_KEYS,
) {
    /**
     * The preferences an **Override** import should write: the full file's preferences when every
     * key is present, otherwise [local] with only this file's present keys applied.
     */
    fun preferencesPreservingLocal(local: UserPreferences): UserPreferences {
        if (presentPreferenceKeys.containsAll(ALL_PREFERENCE_KEYS)) return preferences
        val keys = presentPreferenceKeys
        fun <T> pick(key: String, fromFile: T, fallback: T): T = if (key in keys) fromFile else fallback
        return local.copy(
            preferredPolishVoice = pick(
                "preferredPolishVoice",
                preferences.preferredPolishVoice,
                local.preferredPolishVoice,
            ),
            slowRate = pick("slowRate", preferences.slowRate, local.slowRate),
            autoPlayAudio = pick("autoPlayAudio", preferences.autoPlayAudio, local.autoPlayAudio),
            keepScreenOn = pick("keepScreenOn", preferences.keepScreenOn, local.keepScreenOn),
            reduceMotion = pick("reduceMotion", preferences.reduceMotion, local.reduceMotion),
            role = pick("role", preferences.role, local.role),
            onboardingComplete = pick(
                "onboardingComplete",
                preferences.onboardingComplete,
                local.onboardingComplete,
            ),
            dailyReminderEnabled = pick(
                "dailyReminderEnabled",
                preferences.dailyReminderEnabled,
                local.dailyReminderEnabled,
            ),
            reminderTime = pick("reminderTime", preferences.reminderTime, local.reminderTime),
            studySecondsToday = pick(
                "studySecondsToday",
                preferences.studySecondsToday,
                local.studySecondsToday,
            ),
            studySecondsDate = pick(
                "studySecondsDate",
                preferences.studySecondsDate,
                local.studySecondsDate,
            ),
            newCardsPerDay = pick("newCardsPerDay", preferences.newCardsPerDay, local.newCardsPerDay),
            reviewsPerDay = pick("reviewsPerDay", preferences.reviewsPerDay, local.reviewsPerDay),
            throttleActive = pick("throttleActive", preferences.throttleActive, local.throttleActive),
            throttleNewCap = pick("throttleNewCap", preferences.throttleNewCap, local.throttleNewCap),
            throttleEvaluatedOn = pick(
                "throttleEvaluatedOn",
                preferences.throttleEvaluatedOn,
                local.throttleEvaluatedOn,
            ),
            wordsKnownMinIntervalDays = pick(
                "wordsKnownMinIntervalDays",
                preferences.wordsKnownMinIntervalDays,
                local.wordsKnownMinIntervalDays,
            ),
        )
    }

    companion object {
        val ALL_PREFERENCE_KEYS: Set<String> = setOf(
            "preferredPolishVoice",
            "slowRate",
            "autoPlayAudio",
            "keepScreenOn",
            "reduceMotion",
            "role",
            "onboardingComplete",
            "dailyReminderEnabled",
            "reminderTime",
            "studySecondsToday",
            "studySecondsDate",
            "newCardsPerDay",
            "reviewsPerDay",
            "throttleActive",
            "throttleNewCap",
            "throttleEvaluatedOn",
            "wordsKnownMinIntervalDays",
        )

        val EMPTY = ProgressSnapshot(
            cardStates = emptyList(),
            reviewLogs = emptyList(),
            lessonProgress = emptyList(),
            lessonNotes = emptyList(),
            preferences = UserPreferences(),
            presentPreferenceKeys = emptySet(),
        )
    }
}
