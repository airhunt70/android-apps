package com.kimi.polishlessonapp.prefs

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.TemporaryFolder

@RunWith(AndroidJUnit4::class)
class PreferencesRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope

    private fun repository(): PreferencesRepository {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { File(tmp.root, "user_preferences.preferences_pb") },
        )
        return PreferencesRepository(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun defaultsMatchTheSpecWhenNothingIsStored() = runTest {
        val prefs = repository().preferences.first()

        assertNull(prefs.preferredPolishVoice)
        assertEquals(0.75f, prefs.slowRate, 0.0f)
        assertFalse(prefs.autoPlayAudio)
        assertTrue(prefs.keepScreenOn)
        assertFalse(prefs.reduceMotion)
        assertEquals(UserPreferences.ROLE_LEARNER, prefs.role)
        assertFalse(prefs.onboardingComplete)
        assertTrue(prefs.dailyReminderEnabled)
        assertEquals("19:00", prefs.reminderTime)
        assertEquals(0, prefs.studySecondsToday)
        assertNull(prefs.studySecondsDate)
    }

    @Test
    fun roundTripsEveryPhaseTwoPreference() = runTest {
        val repository = repository()

        repository.setPreferredPolishVoice("pl-offline")
        repository.setSlowRate(0.5f)
        repository.setAutoPlayAudio(true)
        repository.setKeepScreenOn(true)
        repository.setReduceMotion(true)
        repository.setRole(UserPreferences.ROLE_TEACHER)

        val prefs = repository.preferences.first()
        assertEquals("pl-offline", prefs.preferredPolishVoice)
        assertEquals(0.5f, prefs.slowRate, 0.0f)
        assertTrue(prefs.autoPlayAudio)
        assertTrue(prefs.keepScreenOn)
        assertTrue(prefs.reduceMotion)
        assertEquals(UserPreferences.ROLE_TEACHER, prefs.role)
    }

    @Test
    fun clampsSlowRateToTheAllowedRange() = runTest {
        val repository = repository()

        repository.setSlowRate(5.0f)
        assertEquals(1.0f, repository.preferences.first().slowRate, 0.0f)

        repository.setSlowRate(0.0f)
        assertEquals(0.25f, repository.preferences.first().slowRate, 0.0f)
    }

    @Test
    fun clearingThePreferredVoiceRemovesIt() = runTest {
        val repository = repository()
        repository.setPreferredPolishVoice("pl-offline")

        repository.setPreferredPolishVoice(null)

        assertNull(repository.preferences.first().preferredPolishVoice)
    }

    @Test
    fun completingOnboardingPersistsTheRoleAndTheFlag() = runTest {
        val repository = repository()

        repository.completeOnboarding(UserPreferences.ROLE_TEACHER)

        val prefs = repository.preferences.first()
        assertTrue(prefs.onboardingComplete)
        assertEquals(UserPreferences.ROLE_TEACHER, prefs.role)
    }

    @Test
    fun anUnknownOnboardingRoleFallsBackToLearner() = runTest {
        val repository = repository()

        repository.completeOnboarding("ADMIN")

        assertTrue(repository.preferences.first().onboardingComplete)
        assertEquals(UserPreferences.ROLE_LEARNER, repository.preferences.first().role)
    }

    @Test
    fun reminderTimeNormalizesAndFallsBack() = runTest {
        val repository = repository()

        repository.setReminderTime("7:5")
        assertEquals("07:05", repository.preferences.first().reminderTime)

        repository.setReminderTime("not a time")
        assertEquals("19:00", repository.preferences.first().reminderTime)
    }

    @Test
    fun dailyReminderTogglesOff() = runTest {
        val repository = repository()

        repository.setDailyReminderEnabled(false)

        assertFalse(repository.preferences.first().dailyReminderEnabled)
    }

    @Test
    fun studySecondsAccumulateWithinADayAndResetOnANewDay() = runTest {
        val repository = repository()

        repository.addStudySeconds(90, "2026-09-14")
        repository.addStudySeconds(30, "2026-09-14")
        assertEquals(120, repository.preferences.first().studySecondsToday)
        assertEquals("2026-09-14", repository.preferences.first().studySecondsDate)

        repository.addStudySeconds(45, "2026-09-15")
        assertEquals(45, repository.preferences.first().studySecondsToday)
        assertEquals("2026-09-15", repository.preferences.first().studySecondsDate)
    }

    @Test
    fun zeroSecondsDoesNotWriteAnything() = runTest {
        val repository = repository()

        repository.addStudySeconds(0, "2026-09-14")

        assertEquals(0, repository.preferences.first().studySecondsToday)
    }
}
