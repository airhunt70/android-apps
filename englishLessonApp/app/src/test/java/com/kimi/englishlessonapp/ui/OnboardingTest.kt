package com.kimi.englishlessonapp.ui

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.prefs.PreferencesRepository
import com.kimi.englishlessonapp.prefs.UserPreferences
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.TemporaryFolder

/** Onboarding gate → persisted role → landing route, end to end (SPEC "Onboarding & roles"). */
@RunWith(AndroidJUnit4::class)
class OnboardingTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope

    private fun repository(): PreferencesRepository {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tmp.root, "onboarding.preferences_pb") },
        )
        return PreferencesRepository(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun onboardingIsGatedUntilARoleIsChosenAndThenRoutesByRole() = runTest {
        val repository = repository()

        assertTrue(shouldShowOnboarding(repository.preferences.first().onboardingComplete))

        repository.completeOnboarding(UserPreferences.ROLE_TEACHER)

        val prefs = repository.preferences.first()
        assertFalse(shouldShowOnboarding(prefs.onboardingComplete))
        assertEquals(UserPreferences.ROLE_TEACHER, prefs.role)
        assertEquals(AppTab.HOME, defaultTabForRole(prefs.role))
    }

    @Test
    fun aLearnerChoiceLandsOnReview() = runTest {
        val repository = repository()

        repository.completeOnboarding(UserPreferences.ROLE_LEARNER)

        val prefs = repository.preferences.first()
        assertTrue(prefs.onboardingComplete)
        assertEquals(AppTab.REVIEW, defaultTabForRole(prefs.role))
    }
}
