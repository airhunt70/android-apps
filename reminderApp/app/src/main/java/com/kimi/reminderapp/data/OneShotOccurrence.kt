package com.kimi.reminderapp.data

import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus

/**
 * Reopens a completed one-shot To Do occurrence. A one-shot occurrence must always be
 * `occurrenceDate = null`; forcing it here means a dated row from a prior Daily life can never be
 * reopened as a To Do and leak into daily counts.
 */
internal fun OccurrenceEntity.reopenAsOneShot(scheduledAt: Long?): OccurrenceEntity = copy(
    occurrenceDate = null,
    scheduledAt = scheduledAt,
    status = OccurrenceStatus.PENDING,
    completedAt = null,
    lastNotifiedAt = null,
    snoozedUntil = null,
    repeatCount = 0,
)
