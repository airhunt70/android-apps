package com.kimi.englishlessonapp.reminder

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * Pure helpers for the single daily reminder's wall-clock time (SPEC "Daily reminder").
 *
 * The reminder is a **one-shot rescheduled on completion**, so it must fire at the next real
 * occurrence of the user's chosen local time — not 24h after install. All math goes through
 * [ZoneId], so a DST jump or a timezone change re-homes the instant instead of corrupting it.
 */
object ReminderTime {
    const val DEFAULT = "19:00"

    private val DEFAULT_TIME: LocalTime = LocalTime.of(19, 0)
    private val FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /** Accepts `H:mm`, `HH:mm` and `HH:mm:ss` (a user typing "7:5" is still valid). */
    private val PARSE: DateTimeFormatter = DateTimeFormatter.ofPattern("H:m[:s]")

    /** Normalizes an `H:mm`/`HH:mm[:ss]` clock string to `HH:mm`, or `null` when unparseable. */
    fun normalize(raw: String?): String? {
        val parsed = parseOrNull(raw) ?: return null
        return parsed.format(FORMAT)
    }

    /** Parses [raw] into a [LocalTime], falling back to [DEFAULT] when absent or malformed. */
    fun parse(raw: String?): LocalTime = parseOrNull(raw) ?: DEFAULT_TIME

    private fun parseOrNull(raw: String?): LocalTime? {
        if (raw.isNullOrBlank()) return null
        return try {
            LocalTime.parse(raw.trim(), PARSE)
        } catch (_: DateTimeParseException) {
            null
        }
    }

    /**
     * The next instant [time] occurs strictly after [now] in [zone]. When that local time does not
     * exist on the target day (spring-forward DST gap) the zone rules push it forward, and an
     * ambiguous fall-back time resolves to the earlier offset — both remain a single, valid instant.
     */
    fun nextTrigger(now: Instant, time: LocalTime, zone: ZoneId): Instant {
        val zoned = now.atZone(zone)
        val today = zoned.toLocalDate().atTime(time).atZone(zone).toInstant()
        if (today.isAfter(now)) return today
        return zoned.toLocalDate().plusDays(1).atTime(time).atZone(zone).toInstant()
    }

    /** Millis from [now] until the next [time] occurrence, never negative. */
    fun delayMillis(now: Instant, time: LocalTime, zone: ZoneId): Long {
        val delay = nextTrigger(now, time, zone).toEpochMilli() - now.toEpochMilli()
        return delay.coerceAtLeast(0L)
    }
}
