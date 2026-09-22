package com.kimi.polishlessonapp.backup

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.polishlessonapp.data.local.AppDatabase
import com.kimi.polishlessonapp.data.local.overlay.LessonNote
import com.kimi.polishlessonapp.data.local.overlay.LessonProgress
import com.kimi.polishlessonapp.data.local.overlay.LessonStatus
import com.kimi.polishlessonapp.prefs.PreferencesRepository
import com.kimi.polishlessonapp.prefs.UserPreferences
import com.kimi.polishlessonapp.srs.CardState
import com.kimi.polishlessonapp.srs.Grade
import com.kimi.polishlessonapp.srs.LearningState
import com.kimi.polishlessonapp.srs.ReviewLog
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProgressBackupRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var prefs: PreferencesRepository
    private lateinit var repository: ProgressBackupRepository
    private lateinit var prefScope: CoroutineScope

    private val older = Instant.parse("2026-09-01T00:00:00Z")
    private val newer = Instant.parse("2026-09-10T00:00:00Z")

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        prefScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = prefScope,
            produceFile = { File(tmp.root, "backup.preferences_pb") },
        )
        prefs = PreferencesRepository(dataStore)
        repository = ProgressBackupRepository(db, prefs)
    }

    @After
    fun tearDown() {
        db.close()
        prefScope.cancel()
    }

    private fun state(cardKey: String, learning: LearningState, at: Instant?, orphaned: Boolean = false) =
        CardState(
            cardKey = cardKey,
            state = learning,
            orphaned = orphaned,
            due = at ?: older,
            lastReviewedAt = at,
        )

    private fun log(cardKey: String, at: Instant, grade: Grade) = ReviewLog(
        cardKey = cardKey,
        grade = grade,
        reviewedAt = at,
        priorIntervalDays = 0.0,
        nextIntervalDays = 1.0,
        ease = 2.5,
        elapsedDays = 0,
        scheduledDays = 1,
        stability = null,
        difficulty = null,
        isNewCard = false,
    )

    @Test
    fun mergeKeepsTheNewerCardStateAndDeduplicatesReviewLogs() = runTest {
        db.overlayDao().upsertCardState(state("a", LearningState.REVIEW, older))
        db.overlayDao().insertReviewLog(log("a", older, Grade.GOOD))

        repository.applyMerge(
            ProgressSnapshot(
                cardStates = listOf(state("a", LearningState.LEARNING, newer)),
                reviewLogs = listOf(log("a", older, Grade.GOOD), log("a", newer, Grade.EASY)),
                lessonProgress = emptyList(),
                lessonNotes = emptyList(),
                preferences = UserPreferences(),
            ),
        )

        assertEquals(LearningState.LEARNING, db.overlayDao().getCardState("a")!!.state)
        assertEquals(2, db.overlayDao().getAllReviewLogs().size)
    }

    @Test
    fun mergeKeepsANewerOrphanOrphaned() = runTest {
        db.overlayDao().upsertCardState(state("a", LearningState.REVIEW, older))

        repository.applyMerge(
            ProgressSnapshot(
                cardStates = listOf(state("a", LearningState.SUSPENDED, newer, orphaned = true)),
                reviewLogs = emptyList(),
                lessonProgress = emptyList(),
                lessonNotes = emptyList(),
                preferences = UserPreferences(),
            ),
        )

        val merged = db.overlayDao().getCardState("a")!!
        assertTrue(merged.orphaned)
        assertEquals(LearningState.SUSPENDED, merged.state)
    }

    @Test
    fun mergeKeepsLocalPreferencesAndDoesNotApplyTheFiles() = runTest {
        prefs.setRole(UserPreferences.ROLE_TEACHER)
        prefs.setPreferredPolishVoice("local-voice")
        prefs.setSlowRate(0.5f)

        val result = repository.applyMerge(
            ProgressSnapshot(
                cardStates = emptyList(),
                reviewLogs = emptyList(),
                lessonProgress = emptyList(),
                lessonNotes = emptyList(),
                preferences = UserPreferences(
                    role = UserPreferences.ROLE_LEARNER,
                    preferredPolishVoice = "file-voice",
                    slowRate = 1.0f,
                ),
            ),
        )

        assertEquals(ApplyOutcome.APPLIED, result)
        val current = prefs.preferences.first()
        assertEquals(UserPreferences.ROLE_TEACHER, current.role)
        assertEquals("local-voice", current.preferredPolishVoice)
        assertEquals(0.5f, current.slowRate, 1e-6f)
    }

    @Test
    fun overridePreservesLocalOnboardingAndRoleWhenTheFileOmitsThem() = runTest {
        prefs.completeOnboarding(UserPreferences.ROLE_TEACHER)

        repository.applyOverride(
            ProgressSnapshot(
                cardStates = emptyList(),
                reviewLogs = emptyList(),
                lessonProgress = emptyList(),
                lessonNotes = emptyList(),
                preferences = UserPreferences(
                    role = UserPreferences.ROLE_LEARNER,
                    onboardingComplete = false,
                    slowRate = 0.5f,
                ),
                presentPreferenceKeys = setOf("slowRate"),
            ),
        )

        val current = prefs.preferences.first()
        assertEquals(UserPreferences.ROLE_TEACHER, current.role)
        assertTrue(current.onboardingComplete)
        assertEquals(0.5f, current.slowRate, 1e-6f)
    }

    @Test
    fun overrideAppliesTheFilesPreferences() = runTest {
        prefs.setRole(UserPreferences.ROLE_TEACHER)
        prefs.setPreferredPolishVoice("local-voice")

        repository.applyOverride(
            ProgressSnapshot(
                cardStates = emptyList(),
                reviewLogs = emptyList(),
                lessonProgress = emptyList(),
                lessonNotes = emptyList(),
                preferences = UserPreferences(
                    role = UserPreferences.ROLE_LEARNER,
                    preferredPolishVoice = "file-voice",
                ),
            ),
        )

        val current = prefs.preferences.first()
        assertEquals(UserPreferences.ROLE_LEARNER, current.role)
        assertEquals("file-voice", current.preferredPolishVoice)
    }

    @Test
    fun overrideReplacesOverlaysExactly() = runTest {
        db.overlayDao().upsertCardState(state("old", LearningState.REVIEW, newer))
        db.overlayDao().upsertProgress(LessonProgress("p", "l", LessonStatus.IN_PROGRESS, null, newer))

        val incoming = ProgressSnapshot(
            cardStates = listOf(state("new", LearningState.LEARNING, older)),
            reviewLogs = listOf(log("new", older, Grade.GOOD)),
            lessonProgress = listOf(LessonProgress("p", "l", LessonStatus.DONE, newer, newer)),
            lessonNotes = listOf(LessonNote("p", "l", "note", newer)),
            preferences = UserPreferences(role = UserPreferences.ROLE_TEACHER),
        )

        repository.applyOverride(incoming)

        assertNull(db.overlayDao().getCardState("old"))
        assertNotNull(db.overlayDao().getCardState("new"))
        assertEquals(1, db.overlayDao().getAllReviewLogs().size)
        assertEquals(LessonStatus.DONE, db.overlayDao().getProgress("p", "l")!!.status)
        assertEquals("note", db.overlayDao().getNote("p", "l")!!.body)
        assertEquals(UserPreferences.ROLE_TEACHER, prefs.preferences.first().role)
    }

    @Test
    fun overrideWithAnEmptySnapshotKeepsLocalPreferences() = runTest {
        prefs.setRole(UserPreferences.ROLE_TEACHER)
        prefs.setNewCardsPerDay(7)

        repository.applyOverride(ProgressSnapshot.EMPTY)

        val current = prefs.preferences.first()
        assertEquals(UserPreferences.ROLE_TEACHER, current.role)
        assertEquals(7, current.newCardsPerDay)
    }

    @Test
    fun snapshotRoundTripsThroughJsonAndOverride() = runTest {
        db.overlayDao().upsertCardState(state("a", LearningState.REVIEW, newer))
        db.overlayDao().upsertProgress(LessonProgress("p", "l", LessonStatus.DONE, newer, newer))
        db.overlayDao().upsertNote(LessonNote("p", "l", "body", newer))
        prefs.setPreferredPolishVoice("pl-voice")

        val encoded = ProgressJson.encode(repository.snapshot(), newer)

        db.overlayDao().deleteAllCardStates()
        db.overlayDao().deleteAllProgress()
        db.overlayDao().deleteAllNotes()
        prefs.setPreferredPolishVoice(null)

        repository.applyOverride(ProgressJson.decode(encoded))

        assertEquals(LearningState.REVIEW, db.overlayDao().getCardState("a")!!.state)
        assertEquals("body", db.overlayDao().getNote("p", "l")!!.body)
        assertEquals("pl-voice", prefs.preferences.first().preferredPolishVoice)
    }
}
