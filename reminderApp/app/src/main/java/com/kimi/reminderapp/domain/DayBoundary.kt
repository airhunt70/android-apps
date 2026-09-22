package com.kimi.reminderapp.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object DayBoundary {
    fun today(zone: ZoneId): LocalDate = LocalDate.now(zone)

    fun startOfDay(date: LocalDate, zone: ZoneId): Instant = date.atStartOfDay(zone).toInstant()

    fun startOfDayMillis(date: LocalDate, zone: ZoneId): Long = startOfDay(date, zone).toEpochMilli()

    fun dateOf(epochMillis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
}
