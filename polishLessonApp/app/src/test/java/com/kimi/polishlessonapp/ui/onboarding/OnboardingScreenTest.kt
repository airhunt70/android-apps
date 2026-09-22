package com.kimi.polishlessonapp.ui.onboarding

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.polishlessonapp.prefs.PreferencesRepository
import com.kimi.polishlessonapp.prefs.UserPreferences
import com.kimi.polishlessonapp.ui.shouldShowOnboarding
import com.kimi.polishlessonapp.ui.theme.PolishLessonAppTheme
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Real-Compose coverage for the first-run gate: the role choice renders with Learner preselected,
 * choosing Teacher persists and routes, and the flag suppresses onboarding on the next launch.
 * A tall device qualifier keeps the Continue button on screen (Robolectric's default is tiny).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@Config(qualifiers = "w400dp-h1200dp")
class OnboardingScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope

    private fun preferences(): PreferencesRepository {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tmp.root, "onboarding.preferences_pb") },
        )
        return PreferencesRepository(dataStore)
    }

    @After
    fun tearDown() {
        if (::scope.isInitialized) scope.cancel()
    }

    @Test
    fun firstRunDefaultsToLearnerAndChoosingTeacherPersistsAndNeverReShows() {
        val preferences = preferences()
        val routed = AtomicReference<String?>(null)
        compose.setContent {
            PolishLessonAppTheme {
                OnboardingScreen(onDone = { role -> routed.set(role) })
            }
        }

        compose.onNodeWithContentDescription("Learner, Selected").assertExists().assertIsSelected()
        compose.onNodeWithContentDescription("Teacher").assertExists()

        compose.onNodeWithContentDescription("Teacher").performClick()
        compose.onNodeWithContentDescription("Teacher, Selected").assertExists().assertIsSelected()
        compose.onNodeWithContentDescription("Learner").assertExists()

        compose.onNodeWithContentDescription("Continue as Teacher").performClick()
        // Let the click be processed and the role emitted before blocking the test thread.
        compose.waitUntil(5_000) { routed.get() != null }
        assertEquals(UserPreferences.ROLE_TEACHER, routed.get())

        // The screen only emits the choice; the app persists it (LessonApp's onDone). Persist here
        // on an IO thread so the DataStore write is deterministic under Robolectric.
        val persisted = runBlocking(Dispatchers.IO) {
            preferences.completeOnboarding(routed.get()!!)
            withTimeout(5_000) { preferences.preferences.first() }
        }
        assertEquals(UserPreferences.ROLE_TEACHER, persisted.role)
        assertTrue(persisted.onboardingComplete)
        assertFalse(shouldShowOnboarding(persisted.onboardingComplete))
    }

    @Test
    fun anAlreadyKnownTeacherRoleIsPreselected() {
        compose.setContent {
            PolishLessonAppTheme {
                OnboardingScreen(onDone = {}, defaultRole = UserPreferences.ROLE_TEACHER)
            }
        }

        compose.onNodeWithContentDescription("Teacher, Selected").assertExists().assertIsSelected()
        compose.onNodeWithContentDescription("Learner").assertExists()
    }
}
