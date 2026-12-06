package com.kimi.englishlessonapp.srs

import androidx.room.withTransaction
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.data.local.content.CardEntity
import com.kimi.englishlessonapp.data.local.content.ContentDao
import com.kimi.englishlessonapp.data.local.overlay.OverlayDao
import com.kimi.englishlessonapp.prefs.UserPreferences
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.sync.Mutex

/** A freshly built sitting plus the throttle decision that produced its new-card cap. */
data class ReviewLaunch(
    val session: ReviewSession,
    val throttle: ThrottleDecision,
)

/**
 * Typed outcome of [ReviewRepository.undo]. [AlreadyInFlight] makes a busy guard explicit instead of
 * a silent no-op, mirroring [GradeResult.AlreadyInFlight] (N4).
 */
sealed interface UndoResult {
    data class Applied(val outcome: GradeOutcome) : UndoResult

    /** The session has no grade left to undo. */
    data object NothingToUndo : UndoResult

    /** A grade/undo is already being persisted; ignore the duplicate tap. */
    data object AlreadyInFlight : UndoResult
}

/**
 * The persistence operations the Review screen depends on. Narrow on purpose: the screen only needs
 * to build a sitting, grade/undo, and read the teacher-only redesign lists. [ReviewRepository] is
 * the production implementation; tests can substitute a controllable fake (e.g. to hold a grade
 * in flight and assert the B3 double-tap guard).
 */
interface ReviewOperations {
    suspend fun buildSession(prefs: UserPreferences): ReviewLaunch

    suspend fun grade(session: ReviewSession, grade: Grade, expectedCardKey: String? = null): GradeResult

    suspend fun undo(session: ReviewSession): UndoResult

    suspend fun unsuspend(cardKey: String): CardState?

    suspend fun needsRedesign(): List<CardState>

    suspend fun strandedProduction(): List<ReviewCard>
}

/**
 * Room-backed orchestration of the pure SRS layer. It loads content + overlay, synthesizes `NEW`
 * state for cards without an overlay row, applies the throttle and queue rules, and persists grades
 * in a **single transaction** (CardState + ReviewLog). Undo deletes the just-appended log and
 * restores the prior state in one transaction (SPEC S6).
 */
class ReviewRepository(
    private val database: AppDatabase,
    private val scheduler: Scheduler = Sm2Scheduler(),
    private val queueBuilder: QueueBuilder = QueueBuilder(),
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    /**
     * Single-flight guard shared by [grade] and [undo]: a duplicate tap is ignored while one write
     * is being persisted (B3/N4). Injectable so tests can force the busy path deterministically.
     */
    private val operationGuard: Mutex = Mutex(),
    private val clock: () -> Instant = Instant::now,
) : ReviewOperations {
    private val contentDao: ContentDao get() = database.contentDao()
    private val overlayDao: OverlayDao get() = database.overlayDao()

    override suspend fun buildSession(prefs: UserPreferences): ReviewLaunch {
        val now = clock()
        val cards = contentDao.getAllCards().map { it.toReviewCard() }
        val states = synthesizedStates(cards, now)
        val logs = overlayDao.getAllReviewLogs()
        val throttle = throttleDecision(prefs, now, logs)
        val queue = queueBuilder.build(
            now = now,
            cards = cards,
            states = states,
            reviewLogs = logs,
            newCapPerDay = throttle.newCardCap,
            reviewCapPerDay = prefs.reviewsPerDay,
        )
        return ReviewLaunch(ReviewSession(queue.items, scheduler, priorShowsToday = showsToday(logs, now)), throttle)
    }

    /**
     * Durable "shown today" count per card, derived from `ReviewLog` for the current local day. This
     * is what lets the same-day floor survive a session boundary (S1): if a session ends before the
     * card's second show, the next session still sees the first show and floors the pending step.
     * Undo deletes its `ReviewLog`, so the count stays consistent with the durable state.
     */
    private fun showsToday(logs: List<ReviewLog>, now: Instant): Map<String, Int> {
        val today = now.atZone(zoneId).toLocalDate()
        val counts = HashMap<String, Int>()
        for (log in logs) {
            if (log.reviewedAt.atZone(zoneId).toLocalDate() == today) {
                counts[log.cardKey] = (counts[log.cardKey] ?: 0) + 1
            }
        }
        return counts
    }

    /**
     * Grade the current card and persist `CardState` + `ReviewLog` atomically. The optional
     * [expectedCardKey] is the card the UI displayed; a stale/duplicate tap returns a typed
     * rejection instead of grading the next card (B3).
     */
    override suspend fun grade(
        session: ReviewSession,
        grade: Grade,
        expectedCardKey: String?,
    ): GradeResult {
        val now = clock()
        if (!operationGuard.tryLock()) return GradeResult.AlreadyInFlight
        try {
            val result = session.grade(grade, now, expectedCardKey)
            if (result !is GradeResult.Applied) return result
            val id = database.withTransaction {
                overlayDao.upsertCardState(result.outcome.next)
                overlayDao.insertReviewLog(result.outcome.entry.toEntity())
            }
            session.attachLogId(id)
            return GradeResult.Applied(result.outcome.copy(logId = id))
        } finally {
            operationGuard.unlock()
        }
    }

    /**
     * Undo the last grade in this session: delete its log **by primary key** (exactly one row, even
     * when another row shares `(cardKey, reviewedAt)`) and restore the prior state (S7). Uses the
     * same single-flight guard as [grade], so an undo cannot interleave with a grade write (N4).
     */
    override suspend fun undo(session: ReviewSession): UndoResult {
        if (!operationGuard.tryLock()) return UndoResult.AlreadyInFlight
        try {
            val outcome = session.undo() ?: return UndoResult.NothingToUndo
            database.withTransaction {
                if (outcome.logId != 0L) overlayDao.deleteReviewLog(outcome.logId)
                overlayDao.upsertCardState(outcome.priorState)
            }
            return UndoResult.Applied(outcome)
        } finally {
            operationGuard.unlock()
        }
    }

    /** Manual unsuspend (SPEC: restores `priorState`, or `REVIEW` when null). */
    override suspend fun unsuspend(cardKey: String): CardState? {
        val state = overlayDao.getCardState(cardKey) ?: return null
        val restored = scheduler.unsuspend(state)
        overlayDao.upsertCardState(restored)
        return restored
    }

    override suspend fun needsRedesign(): List<CardState> =
        ReviewStats.needsRedesign(overlayDao.getAllCardStates())

    /**
     * Production cards whose recognition partner is absent, `SUSPENDED`, or orphaned — surfaced
     * instead of being staged out forever (S5/N3).
     */
    override suspend fun strandedProduction(): List<ReviewCard> {
        val cards = contentDao.getAllCards().map { it.toReviewCard() }
        val now = clock()
        return queueBuilder.strandedProduction(cards, synthesizedStates(cards, now))
    }

    suspend fun homeStats(prefs: UserPreferences, now: Instant = clock()): HomeStats {
        val cards = contentDao.getAllCards().map { it.toReviewCard() }
        val stored = overlayDao.getAllCardStates()
        val storedKeys = stored.mapTo(HashSet()) { it.cardKey }
        // New states are synthesized for never-studied cards so the due hero is not 0 (N8); stored
        // states for cards no longer in content are kept so "words known" is not lost before orphan cleanup.
        val states = stored + cards.filter { it.cardKey !in storedKeys }.map { scheduler.newCard(it.cardKey, now) }
        val logs = overlayDao.getAllReviewLogs()
        val progress = overlayDao.getAllProgress()
        val throttle = throttleDecision(prefs, now, logs)
        val today = now.atZone(zoneId).toLocalDate()
        val introducedToday =
            logs.count { it.isNewCard && it.reviewedAt.atZone(zoneId).toLocalDate() == today }
        val newAllowance = (throttle.newCardCap - introducedToday).coerceAtLeast(0)
        // Study seconds are only valid for the local day they were accumulated on; a stale date
        // reads as zero rather than leaking yesterday's minutes into today's tile.
        val storedSeconds = prefs.studySecondsToday.takeIf { prefs.studySecondsDate == today.toString() } ?: 0
        return ReviewStats.home(
            states = states,
            logs = logs,
            now = now,
            zoneId = zoneId,
            wordsKnownMinIntervalDays = prefs.wordsKnownMinIntervalDays.toDouble(),
            newAllowance = newAllowance,
            minutesStudied = storedSeconds / 60,
            lessonProgress = progress,
        )
    }

    private suspend fun synthesizedStates(cards: List<ReviewCard>, now: Instant): Map<String, CardState> {
        val stored = overlayDao.getAllCardStates().associateBy { it.cardKey }
        return cards.associate { card ->
            card.cardKey to (stored[card.cardKey] ?: scheduler.newCard(card.cardKey, now))
        }
    }

    private fun throttleDecision(
        prefs: UserPreferences,
        now: Instant,
        logs: List<ReviewLog>,
    ): ThrottleDecision = ThrottlePolicy.evaluate(
        baseCap = prefs.newCardsPerDay,
        previousCap = prefs.throttleNewCap,
        previousActive = prefs.throttleActive,
        now = now,
        logs = logs,
        lastEvaluatedOn = prefs.throttleEvaluatedOn?.let(LocalDate::parse),
        zoneId = zoneId,
    )

    private fun CardEntity.toReviewCard(): ReviewCard = ReviewCard(
        cardKey = cardKey,
        packId = packId,
        lessonKey = lessonKey,
        type = type,
        prompt = prompt,
        answer = answer,
        audioText = audioText,
        stableId = sourceId,
        ordinal = ordinal,
    )
}
