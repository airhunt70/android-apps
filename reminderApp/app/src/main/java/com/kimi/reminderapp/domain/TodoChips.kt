package com.kimi.reminderapp.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class TodoChip {
    DUE_OVERDUE,
    DUE_TODAY,
    DUE_TOMORROW,
    DUE_LATER,
    AIM_THIS_WEEK,
    AIM_LATER,
}

object TodoChips {
    private const val AIM_WINDOW_DAYS = 7L

    fun classify(dueAt: Long?, softDueAt: Long?, today: LocalDate, zone: ZoneId): TodoChip? {
        if (dueAt != null) {
            val date = Instant.ofEpochMilli(dueAt).atZone(zone).toLocalDate()
            return when {
                date.isBefore(today) -> TodoChip.DUE_OVERDUE
                date == today -> TodoChip.DUE_TODAY
                date == today.plusDays(1) -> TodoChip.DUE_TOMORROW
                else -> TodoChip.DUE_LATER
            }
        }
        if (softDueAt != null) {
            val date = Instant.ofEpochMilli(softDueAt).atZone(zone).toLocalDate()
            return if (date.isBefore(today.plusDays(AIM_WINDOW_DAYS + 1))) {
                TodoChip.AIM_THIS_WEEK
            } else {
                TodoChip.AIM_LATER
            }
        }
        return null
    }
}
