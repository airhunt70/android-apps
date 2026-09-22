package com.kimi.reminderapp.data

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch

internal fun Flow<Preferences>.catchIoAsEmptyPreferences(): Flow<Preferences> =
    catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }
