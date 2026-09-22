package com.kimi.reminderapp.domain

object RepeatIntervals {
    val PRESETS = listOf(15, 30, 60, 120)

    const val DEFAULT_MINUTES = 120
    const val MIN_MINUTES = 5
    const val MAX_MINUTES = 24 * 60

    fun isPreset(minutes: Int): Boolean = minutes in PRESETS

    fun parseIntervalOrNull(input: String): Int? {
        val value = input.trim().toIntOrNull() ?: return null
        return if (value in MIN_MINUTES..MAX_MINUTES) value else null
    }

    fun isValidInterval(input: String): Boolean = parseIntervalOrNull(input) != null
}
