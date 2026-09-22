package com.kimi.polishlessonapp.backup

import com.kimi.polishlessonapp.data.local.overlay.LessonNote
import com.kimi.polishlessonapp.data.local.overlay.LessonProgress
import com.kimi.polishlessonapp.data.local.overlay.LessonStatus
import com.kimi.polishlessonapp.json.Json
import com.kimi.polishlessonapp.json.JsonValue
import com.kimi.polishlessonapp.prefs.UserPreferences
import com.kimi.polishlessonapp.srs.CardState
import com.kimi.polishlessonapp.srs.Grade
import com.kimi.polishlessonapp.srs.LearningState
import com.kimi.polishlessonapp.srs.ReviewLog
import com.kimi.polishlessonapp.srs.SrsConstants
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressJsonTest {
    private val now = Instant.parse("2026-09-14T10:00:00Z")
    private val earlier = Instant.parse("2026-09-01T10:00:00Z")

    private fun snapshot() = ProgressSnapshot(
        cardStates = listOf(
            CardState(
                cardKey = "addon/lsn1/recognition/abc",
                state = LearningState.REVIEW,
                priorState = LearningState.LEARNING,
                orphaned = true,
                due = now,
                intervalDays = 9.0,
                ease = 2.1,
                stability = 3.5,
                difficulty = null,
                elapsedDays = 2,
                scheduledDays = 9,
                reps = 4,
                lapses = 1,
                learningStep = 0,
                lastReviewedAt = now,
            ),
        ),
        reviewLogs = listOf(
            ReviewLog(
                id = 7,
                cardKey = "addon/lsn1/recognition/abc",
                grade = Grade.GOOD,
                reviewedAt = now,
                priorIntervalDays = 4.0,
                nextIntervalDays = 9.0,
                ease = 2.1,
                elapsedDays = 4,
                scheduledDays = 9,
                stability = 3.5,
                difficulty = null,
                isNewCard = false,
            ),
        ),
        lessonProgress = listOf(
            LessonProgress("addon", "lsn1", LessonStatus.DONE, completedAt = now, lastViewedAt = earlier),
        ),
        lessonNotes = listOf(LessonNote("addon", "lsn1", "note body", updatedAt = now)),
        preferences = UserPreferences(
            preferredPolishVoice = "pl-pl-x-polska",
            slowRate = 0.5f,
            autoPlayAudio = true,
            keepScreenOn = true,
            reduceMotion = true,
            role = UserPreferences.ROLE_TEACHER,
            newCardsPerDay = 7,
            reviewsPerDay = 42,
            throttleActive = true,
            throttleNewCap = 3,
            throttleEvaluatedOn = "2026-09-14",
            wordsKnownMinIntervalDays = 30,
        ),
    )

    @Test
    fun roundTripsTheWholeSnapshot() {
        val encoded = ProgressJson.encode(snapshot(), now)

        assertEquals(snapshot(), ProgressJson.decode(encoded))
    }

    @Test
    fun decodeRecordsWhichPreferenceKeysWerePresent() {
        val text = "{\"schemaVersion\":1,\"cardStates\":[],\"reviewLogs\":[],\"lessonProgress\":[]," +
            "\"lessonNotes\":[],\"preferences\":{\"role\":\"TEACHER\",\"slowRate\":0.5}}"

        val snapshot = ProgressJson.decode(text)

        assertEquals(setOf("role", "slowRate"), snapshot.presentPreferenceKeys)
    }

    @Test
    fun aFullExportMarksEveryPreferenceKeyAsPresent() {
        val decoded = ProgressJson.decode(ProgressJson.encode(snapshot(), now))

        assertEquals(ProgressSnapshot.ALL_PREFERENCE_KEYS, decoded.presentPreferenceKeys)
    }

    @Test
    fun writesAnIntegerSchemaVersionAtTheTopLevel() {
        val root = Json.parse(ProgressJson.encode(snapshot(), now)) as JsonValue.Obj

        assertEquals(ProgressJson.SCHEMA_VERSION, (root["schemaVersion"] as JsonValue.Num).toIntExact())
    }

    @Test
    fun refusesANewerSchemaVersionWithAClearMessage() {
        val bumped = ProgressJson.encode(snapshot(), now)
            .replace("\"schemaVersion\":1", "\"schemaVersion\":2")

        val error = assertThrows(ProgressImportException::class.java) {
            ProgressJson.decode(bumped)
        }

        assertTrue(error.message!!.contains("schemaVersion 2"))
        assertTrue(error.message!!.contains("update the app"))
    }

    @Test
    fun acceptsAnEqualSchemaVersion() {
        assertEquals(snapshot(), ProgressJson.decode(ProgressJson.encode(snapshot(), now)))
    }

    @Test
    fun aFileWithoutThePhaseFourPreferencesDefaultsThemWithoutFailing() {
        val text = "{\"schemaVersion\":1,\"cardStates\":[],\"reviewLogs\":[],\"lessonProgress\":[]," +
            "\"lessonNotes\":[],\"preferences\":{\"role\":\"TEACHER\",\"slowRate\":0.5}}"

        val preferences = ProgressJson.decode(text).preferences

        assertEquals(UserPreferences.ROLE_TEACHER, preferences.role)
        assertEquals(SrsConstants.NEW_CARDS_PER_DAY, preferences.newCardsPerDay)
        assertEquals(SrsConstants.REVIEWS_PER_DAY, preferences.reviewsPerDay)
        assertFalse(preferences.throttleActive)
        assertEquals(SrsConstants.NEW_CARDS_PER_DAY, preferences.throttleNewCap)
        assertNull(preferences.throttleEvaluatedOn)
        assertEquals(SrsConstants.WORDS_KNOWN_MIN_INTERVAL_DAYS.toInt(), preferences.wordsKnownMinIntervalDays)
    }

    @Test
    fun refusesAFileWithoutASchemaVersion() {
        assertThrows(ProgressImportException::class.java) {
            ProgressJson.decode("{\"cardStates\":[]}")
        }
    }

    @Test
    fun refusesAFileThatIsNotJson() {
        assertThrows(ProgressImportException::class.java) {
            ProgressJson.decode("not json")
        }
    }
}
