package com.kimi.polishlessonapp.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kimi.polishlessonapp.reminder.ReminderTime
import com.kimi.polishlessonapp.srs.SrsConstants
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** Process-wide DataStore for user preferences, corruption-safe (SPEC "DataStore" failure row). */
val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "user_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

/**
 * Reads/writes [UserPreferences]. Reads catch `IOException` and fall back to defaults; writes are
 * guarded against `IOException` so a failed disk write never takes the app down.
 */
class PreferencesRepository(private val dataStore: DataStore<Preferences>) {

    val preferences: Flow<UserPreferences> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { it.toUserPreferences() }

    suspend fun setPreferredPolishVoice(voiceName: String?) =
        edit { prefs -> if (voiceName == null) prefs.remove(PREFERRED_VOICE) else prefs[PREFERRED_VOICE] = voiceName }

    suspend fun setSlowRate(rate: Float) =
        edit { prefs -> prefs[SLOW_RATE] = rate.coerceIn(MIN_RATE, MAX_RATE) }

    suspend fun setAutoPlayAudio(enabled: Boolean) =
        edit { prefs -> prefs[AUTO_PLAY] = enabled }

    suspend fun setKeepScreenOn(enabled: Boolean) =
        edit { prefs -> prefs[KEEP_SCREEN_ON] = enabled }

    suspend fun setReduceMotion(enabled: Boolean) =
        edit { prefs -> prefs[REDUCE_MOTION] = enabled }

    suspend fun setRole(role: String) =
        edit { prefs -> prefs[ROLE] = if (role == UserPreferences.ROLE_TEACHER) role else UserPreferences.ROLE_LEARNER }

    /** Persists the onboarding choice in one write: the role plus the "never show again" flag. */
    suspend fun completeOnboarding(role: String) = edit { prefs ->
        prefs[ROLE] = if (role == UserPreferences.ROLE_TEACHER) role else UserPreferences.ROLE_LEARNER
        prefs[ONBOARDING_COMPLETE] = true
    }

    suspend fun setDailyReminderEnabled(enabled: Boolean) =
        edit { prefs -> prefs[DAILY_REMINDER_ENABLED] = enabled }

    suspend fun setReminderTime(raw: String) = edit { prefs ->
        prefs[REMINDER_TIME] = ReminderTime.normalize(raw) ?: ReminderTime.DEFAULT
    }

    /**
     * Accumulates foreground study time for the local day [todayIso]; a new day resets the counter
     * (the local-day boundary is computed by the caller via the injected clock/zone).
     */
    suspend fun addStudySeconds(seconds: Int, todayIso: String) {
        if (seconds <= 0) return
        edit { prefs ->
            val storedDate = prefs[STUDY_SECONDS_DATE]
            val base = if (storedDate == todayIso) (prefs[STUDY_SECONDS_TODAY] ?: 0) else 0
            prefs[STUDY_SECONDS_TODAY] = base + seconds
            prefs[STUDY_SECONDS_DATE] = todayIso
        }
    }

    suspend fun setNewCardsPerDay(count: Int) = edit { prefs ->
        prefs[NEW_CARDS_PER_DAY] = count.coerceIn(
            UserPreferences.MIN_NEW_CARDS_PER_DAY,
            UserPreferences.MAX_NEW_CARDS_PER_DAY,
        )
    }

    suspend fun setReviewsPerDay(count: Int) = edit { prefs ->
        prefs[REVIEWS_PER_DAY] = count.coerceIn(
            UserPreferences.MIN_REVIEWS_PER_DAY,
            UserPreferences.MAX_REVIEWS_PER_DAY,
        )
    }

    /** Persists the auto-throttle outcome so recovery ramps `+1/day` across sittings. */
    suspend fun setThrottle(active: Boolean, newCardCap: Int, evaluatedOn: String? = null) = edit { prefs ->
        prefs[THROTTLE_ACTIVE] = active
        prefs[THROTTLE_NEW_CAP] = newCardCap.coerceIn(
            UserPreferences.MIN_NEW_CARDS_PER_DAY,
            UserPreferences.MAX_NEW_CARDS_PER_DAY,
        )
        if (evaluatedOn == null) prefs.remove(THROTTLE_EVALUATED_ON) else prefs[THROTTLE_EVALUATED_ON] = evaluatedOn
    }

    suspend fun setWordsKnownMinIntervalDays(days: Int) = edit { prefs ->
        prefs[WORDS_KNOWN_MIN_INTERVAL] = days.coerceAtLeast(1)
    }

    /**
     * Applies a whole [UserPreferences] in one write (used by Override import). Returns `true` on
     * success and `false` when the write failed, so the caller can report a partial failure instead
     * of a silent success.
     */
    suspend fun applyPreferences(value: UserPreferences): Boolean = edit { prefs ->
        if (value.preferredPolishVoice == null) {
            prefs.remove(PREFERRED_VOICE)
        } else {
            prefs[PREFERRED_VOICE] = value.preferredPolishVoice
        }
        prefs[SLOW_RATE] = value.slowRate.coerceIn(MIN_RATE, MAX_RATE)
        prefs[AUTO_PLAY] = value.autoPlayAudio
        prefs[KEEP_SCREEN_ON] = value.keepScreenOn
        prefs[REDUCE_MOTION] = value.reduceMotion
        prefs[ROLE] =
            if (value.role == UserPreferences.ROLE_TEACHER) value.role else UserPreferences.ROLE_LEARNER
        prefs[ONBOARDING_COMPLETE] = value.onboardingComplete
        prefs[DAILY_REMINDER_ENABLED] = value.dailyReminderEnabled
        prefs[REMINDER_TIME] = ReminderTime.normalize(value.reminderTime) ?: ReminderTime.DEFAULT
        prefs[STUDY_SECONDS_TODAY] = value.studySecondsToday.coerceAtLeast(0)
        if (value.studySecondsDate == null) {
            prefs.remove(STUDY_SECONDS_DATE)
        } else {
            prefs[STUDY_SECONDS_DATE] = value.studySecondsDate
        }
        prefs[NEW_CARDS_PER_DAY] = value.newCardsPerDay.coerceIn(
            UserPreferences.MIN_NEW_CARDS_PER_DAY,
            UserPreferences.MAX_NEW_CARDS_PER_DAY,
        )
        prefs[REVIEWS_PER_DAY] = value.reviewsPerDay.coerceIn(
            UserPreferences.MIN_REVIEWS_PER_DAY,
            UserPreferences.MAX_REVIEWS_PER_DAY,
        )
        prefs[THROTTLE_ACTIVE] = value.throttleActive
        prefs[THROTTLE_NEW_CAP] = value.throttleNewCap.coerceIn(
            UserPreferences.MIN_NEW_CARDS_PER_DAY,
            UserPreferences.MAX_NEW_CARDS_PER_DAY,
        )
        if (value.throttleEvaluatedOn == null) {
            prefs.remove(THROTTLE_EVALUATED_ON)
        } else {
            prefs[THROTTLE_EVALUATED_ON] = value.throttleEvaluatedOn
        }
        prefs[WORDS_KNOWN_MIN_INTERVAL] = value.wordsKnownMinIntervalDays.coerceAtLeast(1)
    }

    /** Applies a single-write edit; returns `false` when the disk write failed (previous value kept). */
    private suspend fun edit(transform: (MutablePreferences) -> Unit): Boolean {
        return try {
            dataStore.edit(transform)
            true
        } catch (_: IOException) {
            false
        }
    }

    private fun Preferences.toUserPreferences(): UserPreferences = UserPreferences(
        preferredPolishVoice = this[PREFERRED_VOICE],
        slowRate = (this[SLOW_RATE] ?: UserPreferences.DEFAULT_SLOW_RATE).coerceIn(MIN_RATE, MAX_RATE),
        autoPlayAudio = this[AUTO_PLAY] ?: false,
        keepScreenOn = this[KEEP_SCREEN_ON] ?: true,
        reduceMotion = this[REDUCE_MOTION] ?: false,
        role = this[ROLE]?.takeIf { it == UserPreferences.ROLE_TEACHER } ?: UserPreferences.ROLE_LEARNER,
        onboardingComplete = this[ONBOARDING_COMPLETE] ?: false,
        dailyReminderEnabled = this[DAILY_REMINDER_ENABLED] ?: true,
        reminderTime = ReminderTime.normalize(this[REMINDER_TIME]) ?: ReminderTime.DEFAULT,
        studySecondsToday = (this[STUDY_SECONDS_TODAY] ?: 0).coerceAtLeast(0),
        studySecondsDate = this[STUDY_SECONDS_DATE],
        newCardsPerDay = this[NEW_CARDS_PER_DAY] ?: SrsConstants.NEW_CARDS_PER_DAY,
        reviewsPerDay = this[REVIEWS_PER_DAY] ?: SrsConstants.REVIEWS_PER_DAY,
        throttleActive = this[THROTTLE_ACTIVE] ?: false,
        throttleNewCap = this[THROTTLE_NEW_CAP] ?: SrsConstants.NEW_CARDS_PER_DAY,
        throttleEvaluatedOn = this[THROTTLE_EVALUATED_ON],
        wordsKnownMinIntervalDays = this[WORDS_KNOWN_MIN_INTERVAL]
            ?: SrsConstants.WORDS_KNOWN_MIN_INTERVAL_DAYS.toInt(),
    )

    private companion object {
        val PREFERRED_VOICE = stringPreferencesKey("preferredPolishVoice")
        val SLOW_RATE = floatPreferencesKey("slowRate")
        val AUTO_PLAY = booleanPreferencesKey("autoPlayAudio")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keepScreenOn")
        val REDUCE_MOTION = booleanPreferencesKey("reduceMotion")
        val ROLE = stringPreferencesKey("role")
        val ONBOARDING_COMPLETE = booleanPreferencesKey("onboardingComplete")
        val DAILY_REMINDER_ENABLED = booleanPreferencesKey("dailyReminderEnabled")
        val REMINDER_TIME = stringPreferencesKey("reminderTime")
        val STUDY_SECONDS_TODAY = intPreferencesKey("studySecondsToday")
        val STUDY_SECONDS_DATE = stringPreferencesKey("studySecondsDate")
        val NEW_CARDS_PER_DAY = intPreferencesKey("newCardsPerDay")
        val REVIEWS_PER_DAY = intPreferencesKey("reviewsPerDay")
        val THROTTLE_ACTIVE = booleanPreferencesKey("throttleActive")
        val THROTTLE_NEW_CAP = intPreferencesKey("throttleNewCap")
        val THROTTLE_EVALUATED_ON = stringPreferencesKey("throttleEvaluatedOn")
        val WORDS_KNOWN_MIN_INTERVAL = intPreferencesKey("wordsKnownMinIntervalDays")

        const val MIN_RATE = 0.25f
        const val MAX_RATE = 1.0f
    }
}
