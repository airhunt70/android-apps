package com.kimi.englishlessonapp.reader

import com.kimi.englishlessonapp.data.local.overlay.LessonProgress
import com.kimi.englishlessonapp.data.local.overlay.LessonStatus
import com.kimi.englishlessonapp.data.local.overlay.OverlayDao
import com.kimi.englishlessonapp.data.local.overlay.lessonProgressKey
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Writes and reads the lesson **progress overlay** so the Home "Continue" card has a real
 * in-progress lesson. Overlay rows are never touched by pack content replacement (SPEC locked
 * decision #10), so a viewed lesson survives a re-import.
 */
class LessonProgressRepository(private val overlayDao: OverlayDao) {

    fun observeInProgress(): Flow<LessonProgress?> = overlayDao.observeMostRecentInProgress()

    /** `packId/lessonKey` of every lesson marked done, so the Home list can show a completion tick. */
    fun observeCompletedKeys(): Flow<Set<String>> = overlayDao.observeProgress().map { progress ->
        progress.filter { it.status == LessonStatus.DONE }
            .mapTo(mutableSetOf()) { lessonProgressKey(it.packId, it.lessonKey) }
    }

    suspend fun mostRecentInProgress(): LessonProgress? = overlayDao.getMostRecentInProgress()

    /** Opening a lesson marks it in progress; an already-completed lesson is never downgraded. */
    suspend fun markViewed(packId: String, lessonKey: String, now: Instant) {
        val existing = overlayDao.getProgress(packId, lessonKey)
        val status = if (existing?.status == LessonStatus.DONE) LessonStatus.DONE else LessonStatus.IN_PROGRESS
        overlayDao.upsertProgress(
            LessonProgress(
                packId = packId,
                lessonKey = lessonKey,
                status = status,
                completedAt = existing?.completedAt,
                lastViewedAt = now,
            ),
        )
    }

    suspend fun markDone(packId: String, lessonKey: String, now: Instant) {
        val existing = overlayDao.getProgress(packId, lessonKey)
        overlayDao.upsertProgress(
            LessonProgress(
                packId = packId,
                lessonKey = lessonKey,
                status = LessonStatus.DONE,
                completedAt = now,
                lastViewedAt = existing?.lastViewedAt ?: now,
            ),
        )
    }
}
