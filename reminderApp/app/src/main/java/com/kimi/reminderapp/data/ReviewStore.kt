package com.kimi.reminderapp.data

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.first

private val Context.reviewDataStore by preferencesDataStore(name = "daily_review")

class ReviewStore(
    context: Context,
    private val dataStore: DataStore<Preferences> =
        context.applicationContext.reviewDataStore,
) {
    suspend fun lastReviewAt(): Long? =
        dataStore.data
            .catchIoAsEmptyPreferences()
            .first()[KEY_LAST_REVIEW_AT]

    suspend fun markReviewed(atMillis: Long) {
        try {
            dataStore.edit { prefs -> prefs[KEY_LAST_REVIEW_AT] = atMillis }
        } catch (e: IOException) {
            Log.e(TAG, "Failed to persist the review timestamp", e)
        }
    }

    private companion object {
        const val TAG = "ReviewStore"
        val KEY_LAST_REVIEW_AT = longPreferencesKey("last_review_at")
    }
}
