package com.kimi.englishlessonapp.backup

import com.kimi.englishlessonapp.data.local.overlay.LessonNote
import com.kimi.englishlessonapp.data.local.overlay.LessonProgress
import com.kimi.englishlessonapp.data.local.overlay.LessonStatus
import com.kimi.englishlessonapp.srs.CardState
import com.kimi.englishlessonapp.srs.ReviewLog
import java.time.Instant

/**
 * Pure merge policy for a **Merge** import (SPEC "Backup & portability"):
 *
 * - `CardState`: per `cardKey`, the record with the **newer `lastReviewedAt`** wins. An orphaned /
 *   `SUSPENDED` state is just a state: if it is newer than the live card's it stays orphaned. On an
 *   exact tie the **incoming** record wins (`>=`).
 * - `ReviewLog`: append-only; entries are de-duplicated on **`(cardKey, reviewedAt, grade)`**.
 * - `LessonProgress`: fields merge **independently** — the max of `completedAt` and of
 *   `lastViewedAt`, and the **most-complete `status`** (`DONE` beats `IN_PROGRESS` beats
 *   `NOT_STARTED`), so a newer `lastViewedAt` can never regress a completion. Ties prefer incoming.
 * - `LessonNote`: newest `updatedAt` wins; ties prefer incoming.
 *
 * Each function returns only the records that should be written for the incoming snapshot; existing
 * rows that win are left untouched.
 */
object ProgressMerge {

    fun cardStatesToUpsert(existing: List<CardState>, incoming: List<CardState>): List<CardState> {
        val byKey = existing.associateBy { it.cardKey }
        return incoming.filter { candidate ->
            val current = byKey[candidate.cardKey]
            current == null || recency(candidate.lastReviewedAt) >= recency(current.lastReviewedAt)
        }
    }

    fun reviewLogsToInsert(existing: List<ReviewLog>, incoming: List<ReviewLog>): List<ReviewLog> {
        val seen = existing.map(::identityKey).toMutableSet()
        val toInsert = mutableListOf<ReviewLog>()
        for (log in incoming) {
            if (seen.add(identityKey(log))) {
                toInsert += log.copy(id = 0)
            }
        }
        return toInsert
    }

    /**
     * Merges each field of [LessonProgress] independently. The merged row is written when it differs
     * from the local row; otherwise the local row is left untouched.
     */
    fun progressToUpsert(
        existing: List<LessonProgress>,
        incoming: List<LessonProgress>,
    ): List<LessonProgress> {
        val byKey = existing.associateBy { it.packId to it.lessonKey }
        val toUpsert = mutableListOf<LessonProgress>()
        for (candidate in incoming) {
            val current = byKey[candidate.packId to candidate.lessonKey]
            val merged = if (current == null) candidate else mergeProgress(current, candidate)
            if (current == null || merged != current) toUpsert += merged
        }
        return toUpsert
    }

    private fun mergeProgress(local: LessonProgress, incoming: LessonProgress): LessonProgress =
        local.copy(
            status = maxStatus(local.status, incoming.status),
            completedAt = maxInstant(local.completedAt, incoming.completedAt),
            lastViewedAt = maxInstant(local.lastViewedAt, incoming.lastViewedAt),
        )

    private fun maxStatus(a: LessonStatus, b: LessonStatus): LessonStatus {
        val rank = mapOf(
            LessonStatus.NOT_STARTED to 0,
            LessonStatus.IN_PROGRESS to 1,
            LessonStatus.DONE to 2,
        )
        return if ((rank[b] ?: 0) >= (rank[a] ?: 0)) b else a
    }

    private fun maxInstant(a: Instant?, b: Instant?): Instant? = when {
        a == null -> b
        b == null -> a
        b >= a -> b
        else -> a
    }

    fun notesToUpsert(existing: List<LessonNote>, incoming: List<LessonNote>): List<LessonNote> {
        val byKey = existing.associateBy { it.packId to it.lessonKey }
        return incoming.filter { candidate ->
            val current = byKey[candidate.packId to candidate.lessonKey]
            current == null || candidate.updatedAt >= current.updatedAt
        }
    }

    private fun identityKey(log: ReviewLog): Identity = Identity(log.cardKey, log.reviewedAt, log.grade)

    private fun recency(value: Instant?): Instant = value ?: Instant.MIN

    private data class Identity(
        val cardKey: String,
        val reviewedAt: Instant,
        val grade: com.kimi.englishlessonapp.srs.Grade,
    )
}
