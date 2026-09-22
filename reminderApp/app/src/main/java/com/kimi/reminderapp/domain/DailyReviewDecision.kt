package com.kimi.reminderapp.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object DailyReviewDecision {
    fun shouldPost(lastReviewAtMillis: Long?, nowMillis: Long, zone: ZoneId): Boolean {
        if (lastReviewAtMillis == null) return true
        val lastDate = localDate(lastReviewAtMillis, zone)
        val nowDate = localDate(nowMillis, zone)
        return lastDate != nowDate
    }

    /**
     * Runs [captureReviewSnapshot] before [sweepStaleRows]. A review must count overdue / missed
     * doses before the stale-row sweep expires them, otherwise a week of missed daily doses reads
     * as zero overdue. The chain is still materialized and re-armed by the sweep.
     */
    suspend fun <T> snapshotBeforeSweep(
        captureReviewSnapshot: suspend () -> T,
        sweepStaleRows: suspend () -> Unit,
    ): T {
        val snapshot = captureReviewSnapshot()
        sweepStaleRows()
        return snapshot
    }

    private fun localDate(millis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
}
