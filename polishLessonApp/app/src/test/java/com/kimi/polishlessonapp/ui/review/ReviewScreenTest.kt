package com.kimi.polishlessonapp.ui.review

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.polishlessonapp.content.CardType
import com.kimi.polishlessonapp.data.local.AppDatabase
import com.kimi.polishlessonapp.data.local.content.CardEntity
import com.kimi.polishlessonapp.prefs.PreferencesRepository
import com.kimi.polishlessonapp.prefs.UserPreferences
import com.kimi.polishlessonapp.srs.CardState
import com.kimi.polishlessonapp.srs.Grade
import com.kimi.polishlessonapp.srs.GradeResult
import com.kimi.polishlessonapp.srs.LearningState
import com.kimi.polishlessonapp.srs.QueueItem
import com.kimi.polishlessonapp.srs.QueueKind
import com.kimi.polishlessonapp.srs.ReviewCard
import com.kimi.polishlessonapp.srs.ReviewLaunch
import com.kimi.polishlessonapp.srs.ReviewOperations
import com.kimi.polishlessonapp.srs.ReviewSession
import com.kimi.polishlessonapp.srs.Sm2Scheduler
import com.kimi.polishlessonapp.srs.ThrottleDecision
import com.kimi.polishlessonapp.srs.UndoResult
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric-hosted Compose coverage for the rebuilt Review screen: whole-card reveal, the real
 * scheduler interval labels on the grade row, grading advancing through the queue, the B3 in-flight
 * guard, within-session undo (including the durable `ReviewLog` cleanup) and the spoken grade labels.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
class ReviewScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var prefsScope: CoroutineScope
    private lateinit var preferences: PreferencesRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        prefsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        preferences = PreferencesRepository(
            PreferenceDataStoreFactory.create(
                scope = prefsScope,
                produceFile = { File(tmp.root, "review.preferences_pb") },
            ),
        )
    }

    @After
    fun tearDown() {
        prefsScope.cancel()
        db.close()
    }

    private fun insertCard(key: String, prompt: String, answer: String, ordinal: Int, stableId: String): Unit =
        runBlocking {
            db.contentDao().upsertCards(
                listOf(
                    CardEntity(
                        cardKey = key,
                        packId = "core",
                        lessonKey = "lsn1",
                        type = CardType.RECOGNITION,
                        prompt = prompt,
                        answer = answer,
                        audioText = prompt,
                        sourceId = stableId,
                        ordinal = ordinal,
                    ),
                ),
            )
        }

    private fun render(
        role: String = UserPreferences.ROLE_LEARNER,
        operations: ReviewOperations? = null,
    ) {
        compose.setContent {
            com.kimi.polishlessonapp.ui.theme.PolishLessonAppTheme {
                if (operations == null) {
                    ReviewScreen(database = db, preferences = preferences, role = role)
                } else {
                    ReviewScreen(database = db, preferences = preferences, role = role, operations = operations)
                }
            }
        }
    }

    private fun awaitText(text: String) = compose.waitUntil(10_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun tappingTheWholeCardRevealsTheAnswerAndRemovesTheAffordance() {
        insertCard("core/lsn1/recognition/w1", prompt = "słowo", answer = "word", ordinal = 0, stableId = "w1")
        render()

        awaitText("słowo")
        compose.onNodeWithText("word").assertDoesNotExist()
        compose.onNodeWithContentDescription("Tap the card to reveal").assertExists()

        compose.onNodeWithContentDescription("Tap the card to reveal").performClick()

        compose.onNodeWithText("word").assertExists()
        compose.onNodeWithContentDescription("Tap the card to reveal").assertDoesNotExist()
    }

    @Test
    fun gradeButtonsShowTheSchedulersNextIntervalLabelsAndTheirSpokenNames() {
        insertCard("core/lsn1/recognition/w1", prompt = "słowo", answer = "word", ordinal = 0, stableId = "w1")
        render()

        awaitText("słowo")
        compose.onNodeWithContentDescription("Tap the card to reveal").performClick()

        compose.onNodeWithText("Again").assertExists()
        compose.onNodeWithText("Hard").assertExists()
        compose.onNodeWithText("Good").assertExists()
        compose.onNodeWithText("Easy").assertExists()

        compose.onNodeWithText("<1 min").assertExists()
        compose.onAllNodesWithText("<10 min").assertCountEquals(2)
        compose.onNodeWithText("4 d").assertExists()

        compose.onNodeWithContentDescription("Again, next <1 min").assertExists()
        compose.onNodeWithContentDescription("Hard, next <10 min").assertExists()
        compose.onNodeWithContentDescription("Good, next <10 min").assertExists()
        compose.onNodeWithContentDescription("Easy, next 4 d").assertExists()
    }

    @Test
    fun gradingAdvancesToTheNextCardAndPersistsOneReviewLog() {
        val first = "core/lsn1/recognition/a"
        insertCard(first, prompt = "alpha", answer = "Alpha answer", ordinal = 0, stableId = "a")
        insertCard("core/lsn1/recognition/b", prompt = "beta", answer = "Beta answer", ordinal = 1, stableId = "b")
        render()

        awaitText("alpha")
        compose.onNodeWithContentDescription("Tap the card to reveal").performClick()
        compose.onNodeWithText("Good").performClick()

        awaitText("beta")
        compose.onNodeWithText("alpha").assertDoesNotExist()
        assertEquals(1, runBlocking { db.overlayDao().getReviewLogs(first) }.size)
    }

    @Test
    fun theGradeRowIsDisabledWhileAGradeIsInFlight() {
        val key = "core/lsn1/recognition/w1"
        val card = ReviewCard(
            cardKey = key,
            packId = "core",
            lessonKey = "lsn1",
            type = CardType.RECOGNITION,
            prompt = "słowo",
            answer = "word",
            audioText = "słowo",
            stableId = "w1",
        )
        val session = ReviewSession(
            listOf(QueueItem(card, CardState(cardKey = key, state = LearningState.NEW, due = Instant.now()), QueueKind.NEW)),
            Sm2Scheduler(),
        )
        val throttle = ThrottleDecision(
            newCardCap = 10,
            throttleActive = false,
            recall24h = 1.0,
            reviews24h = 0,
            trend7d = 1.0,
            evaluatedOn = LocalDate.of(2026, 9, 14),
        )
        val gate = CompletableDeferred<Unit>()
        var gradeCalls = 0
        val fake = object : ReviewOperations {
            override suspend fun buildSession(prefs: UserPreferences): ReviewLaunch = ReviewLaunch(session, throttle)

            override suspend fun grade(session: ReviewSession, grade: Grade, expectedCardKey: String?): GradeResult {
                gradeCalls++
                withContext(Dispatchers.IO) { gate.await() }
                return GradeResult.EmptyQueue
            }

            override suspend fun undo(session: ReviewSession): UndoResult = UndoResult.NothingToUndo

            override suspend fun unsuspend(cardKey: String): CardState? = null

            override suspend fun needsRedesign(): List<CardState> = emptyList()

            override suspend fun strandedProduction(): List<ReviewCard> = emptyList()
        }

        render(operations = fake)

        awaitText("słowo")
        compose.onNodeWithContentDescription("Tap the card to reveal").performClick()
        compose.onNodeWithText("Good").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Good").assertIsNotEnabled()
        compose.onNodeWithText("Again").assertIsNotEnabled()
        assertEquals(1, gradeCalls)

        gate.complete(Unit)
        compose.waitUntil(10_000) {
            runCatching { compose.onNodeWithText("Good").assertIsEnabled() }.isSuccess
        }
        compose.onNodeWithText("Good").assertIsEnabled()
        assertEquals(1, gradeCalls)
    }

    @Test
    fun theFirstSittingUsesTheSavedCapsNotTheDefaults() {
        runBlocking(Dispatchers.IO) {
            preferences.setNewCardsPerDay(7)
            preferences.setReviewsPerDay(42)
        }
        val key = "core/lsn1/recognition/w1"
        val card = ReviewCard(
            cardKey = key,
            packId = "core",
            lessonKey = "lsn1",
            type = CardType.RECOGNITION,
            prompt = "słowo",
            answer = "word",
            audioText = "słowo",
            stableId = "w1",
        )
        val session = ReviewSession(
            listOf(QueueItem(card, CardState(cardKey = key, state = LearningState.NEW, due = Instant.now()), QueueKind.NEW)),
            Sm2Scheduler(),
        )
        val throttle = ThrottleDecision(
            newCardCap = 10,
            throttleActive = false,
            recall24h = 1.0,
            reviews24h = 0,
            trend7d = 1.0,
            evaluatedOn = LocalDate.of(2026, 9, 14),
        )
        var received: UserPreferences? = null
        var buildCalls = 0
        val fake = object : ReviewOperations {
            override suspend fun buildSession(prefs: UserPreferences): ReviewLaunch {
                buildCalls++
                received = prefs
                return ReviewLaunch(session, throttle)
            }

            override suspend fun grade(session: ReviewSession, grade: Grade, expectedCardKey: String?): GradeResult =
                GradeResult.EmptyQueue

            override suspend fun undo(session: ReviewSession): UndoResult = UndoResult.NothingToUndo

            override suspend fun unsuspend(cardKey: String): CardState? = null

            override suspend fun needsRedesign(): List<CardState> = emptyList()

            override suspend fun strandedProduction(): List<ReviewCard> = emptyList()
        }

        render(operations = fake)

        awaitText("słowo")
        compose.waitForIdle()
        assertEquals(1, buildCalls)
        assertEquals(7, received?.newCardsPerDay)
        assertEquals(42, received?.reviewsPerDay)
    }

    @Test
    fun withinSessionUndoRestoresTheCardAndDeletesItsReviewLog() {
        val first = "core/lsn1/recognition/a"
        insertCard(first, prompt = "alpha", answer = "Alpha answer", ordinal = 0, stableId = "a")
        insertCard("core/lsn1/recognition/b", prompt = "beta", answer = "Beta answer", ordinal = 1, stableId = "b")
        render()

        awaitText("alpha")
        compose.onNodeWithContentDescription("Tap the card to reveal").performClick()
        compose.onNodeWithText("Good").performClick()

        awaitText("beta")
        assertEquals(1, runBlocking { db.overlayDao().getReviewLogs(first) }.size)

        compose.onNodeWithContentDescription("Tap the card to reveal").performClick()
        compose.onNodeWithText("Undo").performClick()

        awaitText("alpha")
        compose.onNodeWithText("beta").assertDoesNotExist()
        assertTrue(runBlocking { db.overlayDao().getReviewLogs(first) }.isEmpty())
    }
}
