package com.kimi.englishlessonapp.ui.settings

import com.kimi.englishlessonapp.backup.ProgressJson
import com.kimi.englishlessonapp.backup.ProgressSnapshot
import com.kimi.englishlessonapp.prefs.UserPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsImportViewModelTest {

    private val partialJson = "{\"schemaVersion\":1,\"cardStates\":[],\"reviewLogs\":[]," +
        "\"lessonProgress\":[],\"lessonNotes\":[],\"preferences\":{\"slowRate\":0.5}}"

    @Test
    fun aPartialImportKeepsItsPreferenceKeysAcrossARestoreCycle() {
        val partial = ProgressJson.decode(partialJson)
        val viewModel = SettingsImportViewModel()

        viewModel.setPending(partial)
        val restored = viewModel.pendingSnapshot!!

        assertEquals(setOf("slowRate"), restored.presentPreferenceKeys)
        assertNotEquals(ProgressSnapshot.ALL_PREFERENCE_KEYS, restored.presentPreferenceKeys)
    }

    @Test
    fun overrideWithARestoredPartialImportKeepsLocalRoleAndOnboarding() {
        val viewModel = SettingsImportViewModel()
        viewModel.setPending(ProgressJson.decode(partialJson))

        val merged = viewModel.pendingSnapshot!!.preferencesPreservingLocal(
            UserPreferences(role = UserPreferences.ROLE_TEACHER, onboardingComplete = true),
        )

        assertEquals(UserPreferences.ROLE_TEACHER, merged.role)
        assertTrue(merged.onboardingComplete)
        assertEquals(0.5f, merged.slowRate, 1e-6f)
    }
}
