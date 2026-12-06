package com.kimi.englishlessonapp.reminder

import com.kimi.englishlessonapp.data.local.overlay.LessonProgress
import com.kimi.englishlessonapp.srs.ReviewLog
import java.time.Instant
import java.time.ZoneId

/**
 * Whether the learner already studied **today** (local day). Used to skip the reminder so it never
 * nags after a session. Both grading a card and viewing/completing a lesson count as studying.
 * Absolute [Instant]s plus a lazy local-day boundary keep DST/travel from skewing the comparison.
 */
object StudyToday {
    fun hasStudiedToday(
        logs: List<ReviewLog>,
        progress: List<LessonProgress>,
        now: Instant,
        zone: ZoneId,
    ): Boolean {
        val today = now.atZone(zone).toLocalDate()
        if (logs.any { it.reviewedAt.atZone(zone).toLocalDate() == today }) return true
        return progress.any { row ->
            row.lastViewedAt?.atZone(zone)?.toLocalDate() == today ||
                row.completedAt?.atZone(zone)?.toLocalDate() == today
        }
    }
}
