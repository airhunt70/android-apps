package com.kimi.englishlessonapp.srs

import com.kimi.englishlessonapp.data.local.overlay.LessonProgress
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Home dashboard aggregates (SPEC "Navigation" / "Habit layer"). */
data class HomeStats(
    val dueToday: Int,
    val wordsKnown: Int,
    val questDaysStudied: Int,
    val questTargetDays: Int,
    val questWindowDays: Int,
    val streakDays: Int,
    val minutesStudied: Int = 0,
)

/**
 * Pure stats over durable overlay state.
 *
 * - **"Words known"** = `REVIEW` cards with `intervalDays >= wordsKnownMinIntervalDays` that are not
 *   orphaned. Suspended cards are excluded because they are not `REVIEW`. This is **not XP**.
 * - **Day boundary** is lazy: `now.atZone(zone).toLocalDate()`; all windows are absolute [Instant]
 *   comparisons, so DST changes cannot skew a day.
 * - **Weekly quest** = distinct study days in the trailing 7 local days (forgiving 5/7).
 * - **Streak** = consecutive study days ending today (or yesterday when today has none) — it breaks
 *   quietly and never shames.
 * - **`dueToday`** counts non-suspended, non-orphaned cards due before the next local day, where
 *   `NEW` cards (synthesized by the caller for never-studied content) are capped by `newAllowance`
 *   so the Home hero reflects the cards Review will actually present (N8).
 */
object ReviewStats {

    fun wordsKnown(
        states: List<CardState>,
        minIntervalDays: Double = SrsConstants.WORDS_KNOWN_MIN_INTERVAL_DAYS,
    ): Int = states.count {
        !it.orphaned && it.state == LearningState.REVIEW && it.intervalDays >= minIntervalDays
    }

    fun needsRedesign(states: List<CardState>): List<CardState> =
        states
            .filter { it.state == LearningState.SUSPENDED && it.lapses >= SrsConstants.LEECH_LAPSES }
            .sortedBy { it.cardKey }

    fun dueToday(
        states: List<CardState>,
        now: Instant,
        zoneId: ZoneId,
        newAllowance: Int = Int.MAX_VALUE,
    ): Int {
        val nextDayStart = nextLocalDayStart(now, zoneId)
        var dueNonNew = 0
        var dueNew = 0
        for (state in states) {
            if (state.orphaned || state.state == LearningState.SUSPENDED) continue
            if (state.due.isBefore(nextDayStart)) {
                if (state.state == LearningState.NEW) dueNew++ else dueNonNew++
            }
        }
        return dueNonNew + minOf(dueNew, newAllowance.coerceAtLeast(0))
    }

    fun home(
        states: List<CardState>,
        logs: List<ReviewLog>,
        now: Instant,
        zoneId: ZoneId,
        wordsKnownMinIntervalDays: Double = SrsConstants.WORDS_KNOWN_MIN_INTERVAL_DAYS,
        newAllowance: Int = Int.MAX_VALUE,
        minutesStudied: Int = 0,
        lessonProgress: List<LessonProgress> = emptyList(),
    ): HomeStats {
        val today = now.atZone(zoneId).toLocalDate()
        // Reading or completing a lesson counts as studying, exactly like a review log (F2), so a
        // reading-only day must feed the weekly quest and the gentle streak.
        val studiedDates = HashSet<LocalDate>()
        logs.mapTo(studiedDates) { it.reviewedAt.atZone(zoneId).toLocalDate() }
        lessonProgress.forEach { row ->
            row.lastViewedAt?.atZone(zoneId)?.toLocalDate()?.let(studiedDates::add)
            row.completedAt?.atZone(zoneId)?.toLocalDate()?.let(studiedDates::add)
        }

        val windowDays = SrsConstants.WEEKLY_QUEST_WINDOW_DAYS
        val questDaysStudied = (0 until windowDays).count { today.minusDays(it.toLong()) in studiedDates }

        var cursor = if (today in studiedDates) today else today.minusDays(1)
        var streak = 0
        while (cursor in studiedDates) {
            streak++
            cursor = cursor.minusDays(1)
        }

        return HomeStats(
            dueToday = dueToday(states, now, zoneId, newAllowance),
            wordsKnown = wordsKnown(states, wordsKnownMinIntervalDays),
            questDaysStudied = questDaysStudied,
            questTargetDays = SrsConstants.WEEKLY_QUEST_TARGET_DAYS,
            questWindowDays = windowDays,
            streakDays = streak,
            minutesStudied = minutesStudied.coerceAtLeast(0),
        )
    }

    private fun nextLocalDayStart(now: Instant, zoneId: ZoneId): Instant =
        now.atZone(zoneId).toLocalDate().plusDays(1).atStartOfDay(zoneId).toInstant()
}
