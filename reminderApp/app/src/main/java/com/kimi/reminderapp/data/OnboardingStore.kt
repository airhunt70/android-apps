package com.kimi.reminderapp.data

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kimi.reminderapp.onboarding.OnboardingPrompt
import com.kimi.reminderapp.onboarding.SnoozeState
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.onboardingDataStore by preferencesDataStore(name = "onboarding")

class OnboardingStore(
    context: Context,
    private val dataStore: DataStore<Preferences> =
        context.applicationContext.onboardingDataStore,
) {
    fun dismissedPrompts(): Flow<Set<String>> =
        dataStore.data
            .catchIoAsEmptyPreferences()
            .map { prefs -> prefs[KEY_DISMISSED] ?: emptySet() }

    suspend fun dismiss(prompts: Set<String>) {
        if (prompts.isEmpty()) return
        try {
            dataStore.edit { prefs ->
                prefs[KEY_DISMISSED] = (prefs[KEY_DISMISSED] ?: emptySet()) + prompts
            }
        } catch (e: IOException) {
            Log.e(TAG, "Failed to persist dismissed onboarding prompts", e)
        }
    }

    fun snoozeState(): Flow<SnoozeState> = dataStore.data
        .catchIoAsEmptyPreferences()
        .map { prefs ->
            SnoozeState(
                snoozedUntilMillis = prefs[KEY_SNOOZED_UNTIL]?.takeIf { it > 0L },
                snoozedPrompts = (prefs[KEY_SNOOZED_PROMPTS] ?: emptySet())
                    .mapNotNull { name -> OnboardingPrompt.entries.firstOrNull { it.name == name } }
                    .toSet(),
                snoozeCount = prefs[KEY_SNOOZE_COUNT] ?: 0,
            )
        }

    suspend fun snooze(prompts: Set<String>, untilMillis: Long) {
        if (prompts.isEmpty()) return
        try {
            dataStore.edit { prefs ->
                prefs[KEY_SNOOZED_UNTIL] = untilMillis
                prefs[KEY_SNOOZED_PROMPTS] = prompts
                prefs[KEY_SNOOZE_COUNT] = (prefs[KEY_SNOOZE_COUNT] ?: 0) + 1
            }
        } catch (e: IOException) {
            Log.e(TAG, "Failed to persist onboarding snooze", e)
        }
    }

    /**
     * Clears only the defer window (reboot / app update), keeping the defer count so a repeatedly
     * deferred card still stops auto-resurfacing once the cap is reached.
     */
    suspend fun clearSnoozeWindow() {
        try {
            dataStore.edit { prefs -> prefs.remove(KEY_SNOOZED_UNTIL) }
        } catch (e: IOException) {
            Log.e(TAG, "Failed to clear onboarding snooze window", e)
        }
    }

    private companion object {
        const val TAG = "OnboardingStore"
        val KEY_DISMISSED = stringSetPreferencesKey("dismissed_prompts")
        val KEY_SNOOZED_UNTIL = longPreferencesKey("snoozed_until")
        val KEY_SNOOZED_PROMPTS = stringSetPreferencesKey("snoozed_prompts")
        val KEY_SNOOZE_COUNT = intPreferencesKey("snooze_count")
    }
}
