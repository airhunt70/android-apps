package com.kimi.englishlessonapp.srs

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.content.CardType
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.data.local.content.CardEntity
import com.kimi.englishlessonapp.data.local.overlay.LessonProgress
import com.kimi.englishlessonapp.data.local.overlay.LessonStatus
import com.kimi.englishlessonapp.prefs.UserPreferences
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReviewRepositoryTest {
    private lateinit var db: AppDatabase
    private val zone = ZoneId.of("UTC")
    private var fixedNow = Instant.parse("2026-09-14T09:00:00Z")
    private val nextDayStart = Instant.parse("2026-09-15T00:00:00Z")
    private lateinit var repository: ReviewRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = ReviewRepository(
            database = db,
            scheduler = Sm2Scheduler(zone),
            queueBuilder = QueueBuilder(zone),
            zoneId = zone,
        ) { fixedNow }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun insertCard(key: String, stableId: String = "w1") = db.contentDao().upsertCards(
        listOf(
            CardEntity(
                cardKey = key,
                packId = "core",
                lessonKey = "lsn1",
                type = CardType.RECOGNITION,
                prompt = "słowo",
                answer = "word",
                audioText = "słowo",
                sourceId = stableId,
                ordinal = 0,
            ),
        ),
    )

    @Test
    fun gradePersistsCardStateAndReviewLogTogether() = runTest {
        val key = "core/lsn1/recognition/w1"
        insertCard(key)

        val session = repository.buildSession(UserPreferences()).session
        assertNotNull(session.current())

        repository.grade(session, Grade.GOOD)

        val state = db.overlayDao().getCardState(key)
        assertNotNull(state)
        assertEquals(LearningState.LEARNING, state!!.state)
        val logs = db.overlayDao().getReviewLogs(key)
        assertEquals(1, logs.size)
        assertEquals(Grade.GOOD, logs.single().grade)
        assertEquals(fixedNow, logs.single().reviewedAt)
    }

    @Test
    fun sessionEndedBeforeSecondShowFloorsThePendingStep() = runTest {
        val key = "core/lsn1/recognition/w1"
        insertCard(key)

        // Session A: the card's first show today, graded Again; the session ends before the
        // in-session second show, so the persisted learning step is now + 1 min and unfloored.
        val first = repository.buildSession(UserPreferences()).session
        repository.grade(first, Grade.AGAIN)
        val afterFirst = db.overlayDao().getCardState(key)!!
        assertEquals(LearningState.LEARNING, afterFirst.state)
        assertEquals(fixedNow.plusSeconds(60), afterFirst.due)

        // A later session today shows the same card a second time; that show must take the floor.
        fixedNow = fixedNow.plusSeconds(61)
        val second = repository.buildSession(UserPreferences()).session
        assertNotNull(second.current())
        assertEquals(key, second.current()!!.card.cardKey)

        val result = repository.grade(second, Grade.GOOD)
        assertTrue(result is GradeResult.Applied)

        val floored = db.overlayDao().getCardState(key)!!
        assertEquals(nextDayStart, floored.due)
        assertEquals(2, db.overlayDao().getReviewLogs(key).size)

        // Once floored, the queue cannot re-enqueue it even well past the 10-minute learning step.
        fixedNow = fixedNow.plusSeconds(30 * 60)
        assertTrue(repository.buildSession(UserPreferences()).session.isEmpty)
    }

    @Test
    fun undoRestoresPriorCardStateAndDeletesTheReviewLog() = runTest {
        val key = "core/lsn1/recognition/w1"
        insertCard(key)
        db.overlayDao().upsertCardState(
            CardState(
                cardKey = key,
                state = LearningState.REVIEW,
                due = fixedNow,
                intervalDays = 10.0,
                ease = 2.5,
                reps = 3,
                learningStep = -1,
                lastReviewedAt = fixedNow.minus(10, ChronoUnit.DAYS),
            ),
        )

        val session = repository.buildSession(UserPreferences()).session
        repository.grade(session, Grade.GOOD)
        assertEquals(25.0, db.overlayDao().getCardState(key)!!.intervalDays, 1e-9)

        repository.undo(session)

        val restored = db.overlayDao().getCardState(key)!!
        assertEquals(LearningState.REVIEW, restored.state)
        assertEquals(10.0, restored.intervalDays, 1e-9)
        assertTrue(db.overlayDao().getReviewLogs(key).isEmpty())
    }

    @Test
    fun undoReturnsAlreadyInFlightWhileAnotherOperationHoldsTheGuard() = runTest {
        val guard = Mutex()
        guard.lock()
        val busy = ReviewRepository(
            database = db,
            scheduler = Sm2Scheduler(zone),
            queueBuilder = QueueBuilder(zone),
            zoneId = zone,
            clock = { fixedNow },
            operationGuard = guard,
        )
        insertCard("core/lsn1/recognition/w1")
        val session = busy.buildSession(UserPreferences()).session

        assertEquals(UndoResult.AlreadyInFlight, busy.undo(session))
    }

    @Test
    fun undoWithNothingToUndoReturnsNothingToUndo() = runTest {
        val session = repository.buildSession(UserPreferences()).session

        assertEquals(UndoResult.NothingToUndo, repository.undo(session))
    }

    @Test
    fun unsuspendRestoresThePriorState() = runTest {
        val key = "core/lsn1/recognition/w1"
        insertCard(key)
        db.overlayDao().upsertCardState(
            CardState(
                cardKey = key,
                state = LearningState.SUSPENDED,
                priorState = LearningState.REVIEW,
                due = fixedNow,
                intervalDays = 10.0,
                lapses = 8,
            ),
        )

        val restored = repository.unsuspend(key)

        assertNotNull(restored)
        assertEquals(LearningState.REVIEW, restored!!.state)
        assertNull(restored.priorState)
        assertEquals(LearningState.REVIEW, db.overlayDao().getCardState(key)!!.state)
    }

    @Test
    fun buildSessionExcludesLeechesAndReportsThemForRedesign() = runTest {
        val leechKey = "core/lsn1/recognition/leech"
        insertCard(leechKey, stableId = "leech")
        db.overlayDao().upsertCardState(
            CardState(
                cardKey = leechKey,
                state = LearningState.SUSPENDED,
                priorState = LearningState.REVIEW,
                due = fixedNow,
                lapses = 8,
            ),
        )

        val session = repository.buildSession(UserPreferences()).session

        assertTrue(session.isEmpty)
        assertEquals(listOf(leechKey), repository.needsRedesign().map { it.cardKey })
    }

    @Test
    fun homeStatsCountsAReadingOnlyDayForTheQuest() = runTest {
        db.overlayDao().upsertProgress(
            LessonProgress(
                packId = "core",
                lessonKey = "lsn1",
                status = LessonStatus.IN_PROGRESS,
                completedAt = null,
                lastViewedAt = fixedNow,
            ),
        )

        val stats = repository.homeStats(UserPreferences())

        assertEquals(1, stats.questDaysStudied)
        assertEquals(1, stats.streakDays)
    }

    @Test
    fun homeStatsCountsWordsKnownFromReviewState() = runTest {
        db.overlayDao().upsertCardStates(
            listOf(
                CardState(cardKey = "a", state = LearningState.REVIEW, due = fixedNow, intervalDays = 30.0),
                CardState(cardKey = "b", state = LearningState.REVIEW, due = fixedNow, intervalDays = 5.0),
            ),
        )

        val stats = repository.homeStats(UserPreferences())

        assertEquals(1, stats.wordsKnown)
    }

    @Test
    fun anUnsuspendedLeechIsEnqueuedAgain() = runTest {
        val key = "core/lsn1/recognition/leech"
        insertCard(key, stableId = "leech")
        db.overlayDao().upsertCardState(
            CardState(
                cardKey = key,
                state = LearningState.SUSPENDED,
                priorState = LearningState.REVIEW,
                due = fixedNow,
                lapses = SrsConstants.LEECH_LAPSES,
            ),
        )

        repository.unsuspend(key)
        val session = repository.buildSession(UserPreferences()).session

        assertNotNull(session.current())
        assertEquals(key, session.current()!!.card.cardKey)
        assertTrue(repository.needsRedesign().isEmpty())
    }

    @Test
    fun duplicateGradeOfTheDisplayedCardIsNotAppliedTwice() = runTest {
        insertCard("core/lsn1/recognition/a", stableId = "a")
        insertCard("core/lsn1/recognition/b", stableId = "b")

        val session = repository.buildSession(UserPreferences()).session
        val displayed = session.current()!!.card.cardKey

        val first = async { repository.grade(session, Grade.GOOD, expectedCardKey = displayed) }
        val second = async { repository.grade(session, Grade.GOOD, expectedCardKey = displayed) }
        val results = listOf(first.await(), second.await())

        assertEquals(1, results.count { it is GradeResult.Applied })
        assertEquals(1, db.overlayDao().getAllReviewLogs().size)
    }

    @Test
    fun undoDeletesOnlyItsOwnLogWhenTimestampsCollide() = runTest {
        val key = "core/lsn1/recognition/w1"
        insertCard(key)
        val session = repository.buildSession(UserPreferences()).session
        repository.grade(session, Grade.GOOD)

        db.overlayDao().insertReviewLog(
            ReviewLog(
                cardKey = key,
                grade = Grade.AGAIN,
                reviewedAt = fixedNow,
                priorIntervalDays = 0.0,
                nextIntervalDays = 0.0,
                ease = 2.5,
                elapsedDays = 0,
                scheduledDays = 0,
                stability = null,
                difficulty = null,
                isNewCard = false,
            ),
        )
        assertEquals(2, db.overlayDao().getReviewLogs(key).size)

        repository.undo(session)

        val remaining = db.overlayDao().getReviewLogs(key)
        assertEquals(1, remaining.size)
        assertEquals(Grade.AGAIN, remaining.single().grade)
    }

    @Test
    fun homeDueTodayCountsUnpersistedNewCardsUpToTheCap() = runTest {
        insertCard("core/lsn1/recognition/a", stableId = "a")
        insertCard("core/lsn1/recognition/b", stableId = "b")
        insertCard("core/lsn1/recognition/c", stableId = "c")

        val stats = repository.homeStats(UserPreferences(newCardsPerDay = 2))

        assertEquals(2, stats.dueToday)
    }

    @Test
    fun strandedProductionReportsCardsWithoutARecognitionPartner() = runTest {
        db.contentDao().upsertCards(
            listOf(
                CardEntity(
                    cardKey = "core/lsn1/production/w1",
                    packId = "core",
                    lessonKey = "lsn1",
                    type = CardType.PRODUCTION,
                    prompt = "word",
                    answer = "słowo",
                    audioText = "słowo",
                    sourceId = "w1",
                    ordinal = 0,
                ),
            ),
        )

        assertEquals(
            listOf("core/lsn1/production/w1"),
            repository.strandedProduction().map { it.cardKey },
        )
    }
}
