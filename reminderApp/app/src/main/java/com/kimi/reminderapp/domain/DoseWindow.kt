package com.kimi.reminderapp.domain

object DoseWindow {
    private const val MILLIS_PER_MINUTE = 60_000L

    fun progress(scheduledAtMillis: Long, windowMinutes: Int, atMillis: Long): Float {
        val windowMillis = windowMillis(windowMinutes) ?: return 0f
        val elapsed = (atMillis - scheduledAtMillis).toFloat() / windowMillis.toFloat()
        return elapsed.coerceIn(0f, 1f)
    }

    fun isWithinWindow(scheduledAtMillis: Long, windowMinutes: Int, atMillis: Long): Boolean {
        val windowMillis = windowMillis(windowMinutes) ?: return false
        return atMillis <= scheduledAtMillis + windowMillis
    }

    fun isOverdue(scheduledAtMillis: Long, windowMinutes: Int, nowMillis: Long): Boolean {
        val windowMillis = windowMillis(windowMinutes) ?: return false
        return nowMillis > scheduledAtMillis + windowMillis
    }

    private fun windowMillis(windowMinutes: Int): Long? =
        if (windowMinutes <= 0) null else windowMinutes.toLong() * MILLIS_PER_MINUTE
}
