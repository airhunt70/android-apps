package com.kimi.reminderapp.data

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class PreferencesWriteGuardTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun onboardingDismissSwallowsIoException() = runTest {
        OnboardingStore(context, ThrowingPreferencesDataStore())
            .dismiss(setOf("NOTIFICATIONS"))
    }

    @Test
    fun reviewMarkReviewedSwallowsIoException() = runTest {
        ReviewStore(context, ThrowingPreferencesDataStore()).markReviewed(123L)
    }

    private class ThrowingPreferencesDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw IOException("store unavailable") }

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences = throw IOException("store unavailable")
    }
}
