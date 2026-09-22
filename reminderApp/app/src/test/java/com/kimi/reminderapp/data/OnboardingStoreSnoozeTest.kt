package com.kimi.reminderapp.data

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.onboarding.OnboardingPrompt
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class OnboardingStoreSnoozeTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    private fun newStore(): OnboardingStore {
        val file = File(context.filesDir, "snooze-${System.nanoTime()}.preferences_pb")
        return OnboardingStore(
            context,
            PreferenceDataStoreFactory.create(produceFile = { file }),
        )
    }

    @Test
    fun snoozePersistsWindowPromptsAndCount() = runTest {
        val store = newStore()

        store.snooze(setOf(OnboardingPrompt.NOTIFICATIONS.name), untilMillis = 5_000L)
        val state = store.snoozeState().first()

        assertEquals(5_000L, state.snoozedUntilMillis)
        assertEquals(setOf(OnboardingPrompt.NOTIFICATIONS), state.snoozedPrompts)
        assertEquals(1, state.snoozeCount)
    }

    @Test
    fun repeatedSnoozesIncrementTheCount() = runTest {
        val store = newStore()

        store.snooze(setOf(OnboardingPrompt.NOTIFICATIONS.name), untilMillis = 1_000L)
        store.snooze(setOf(OnboardingPrompt.NOTIFICATIONS.name), untilMillis = 2_000L)

        assertEquals(2, store.snoozeState().first().snoozeCount)
        assertEquals(2_000L, store.snoozeState().first().snoozedUntilMillis)
    }

    @Test
    fun clearingTheWindowKeepsCountAndPrompts() = runTest {
        val store = newStore()
        store.snooze(setOf(OnboardingPrompt.NOTIFICATIONS.name), untilMillis = 1_000L)

        store.clearSnoozeWindow()

        val state = store.snoozeState().first()
        assertNull(state.snoozedUntilMillis)
        assertEquals(setOf(OnboardingPrompt.NOTIFICATIONS), state.snoozedPrompts)
        assertEquals(1, state.snoozeCount)
    }
}
