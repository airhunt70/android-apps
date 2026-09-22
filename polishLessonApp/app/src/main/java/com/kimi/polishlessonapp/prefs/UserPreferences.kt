package com.kimi.polishlessonapp.prefs

import com.kimi.polishlessonapp.reminder.ReminderTime
import com.kimi.polishlessonapp.srs.SrsConstants

/**
 * User preferences relevant to Phases 2–5 (SPEC "Preferences (DataStore)"). Defaults match the spec;
 * DataStore corruption falls back to [UserPreferences] rather than crashing.
 */
data class UserPreferences(
    val preferredPolishVoice: String? = null,
    val slowRate: Float = DEFAULT_SLOW_RATE,
    val autoPlayAudio: Boolean = false,
    /** SPEC "Keep screen on": the default is on for lessons; the user can turn it off in Settings. */
    val keepScreenOn: Boolean = true,
    val reduceMotion: Boolean = false,
    val role: String = ROLE_LEARNER,
    /** Set once the user has picked a role in onboarding; onboarding never re-shows afterwards. */
    val onboardingComplete: Boolean = false,
    val dailyReminderEnabled: Boolean = true,
    /** Local `HH:mm` clock time for the single daily reminder. */
    val reminderTime: String = ReminderTime.DEFAULT,
    /** Foreground study seconds accumulated on [studySecondsDate] (local ISO date). */
    val studySecondsToday: Int = 0,
    val studySecondsDate: String? = null,
    val newCardsPerDay: Int = SrsConstants.NEW_CARDS_PER_DAY,
    val reviewsPerDay: Int = SrsConstants.REVIEWS_PER_DAY,
    val throttleActive: Boolean = false,
    val throttleNewCap: Int = SrsConstants.NEW_CARDS_PER_DAY,
    /** Last local date (`ISO-8601`) the auto-throttle was evaluated, so it steps at most once/day. */
    val throttleEvaluatedOn: String? = null,
    val wordsKnownMinIntervalDays: Int = SrsConstants.WORDS_KNOWN_MIN_INTERVAL_DAYS.toInt(),
) {
    companion object {
        const val DEFAULT_SLOW_RATE = 0.75f
        const val ROLE_LEARNER = "LEARNER"
        const val ROLE_TEACHER = "TEACHER"
        const val MIN_NEW_CARDS_PER_DAY = 0
        const val MAX_NEW_CARDS_PER_DAY = 50
        const val MIN_REVIEWS_PER_DAY = 10
        const val MAX_REVIEWS_PER_DAY = 500
    }
}
