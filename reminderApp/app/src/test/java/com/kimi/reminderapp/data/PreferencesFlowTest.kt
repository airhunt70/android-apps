package com.kimi.reminderapp.data

import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class PreferencesFlowTest {
    @Test
    fun ioExceptionFallsBackToEmptyPreferences() = runTest {
        val preferences = flow<Preferences> { throw IOException("store unavailable") }
            .catchIoAsEmptyPreferences()
            .first()

        assertTrue(preferences.asMap().isEmpty())
    }

    @Test
    fun nonIoExceptionIsRethrown() = runTest {
        val thrown = runCatching {
            flow<Preferences> { throw IllegalStateException("corrupt") }
                .catchIoAsEmptyPreferences()
                .first()
        }.exceptionOrNull()

        assertTrue(thrown is IllegalStateException)
    }
}
