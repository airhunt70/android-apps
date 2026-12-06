package com.kimi.englishlessonapp.reminder

/**
 * The daily-reminder gates as one pure decision (SPEC "Daily reminder" + failure table).
 *
 * A reminder may only be *scheduled* when the user enabled it **and** notifications are allowed
 * app-wide **and** the channel is enabled; it may only be *posted* when it is also true that the
 * learner has not already studied today. `dailyReminderEnabled == false` therefore never schedules
 * or posts. No Android types leak in here, so every branch is JVM-testable.
 */
data class ReminderDecision(val post: Boolean, val reschedule: Boolean)

object ReminderPolicy {

    fun canSchedule(
        enabled: Boolean,
        permissionGranted: Boolean,
        notificationsEnabled: Boolean,
        channelEnabled: Boolean,
    ): Boolean = enabled && permissionGranted && notificationsEnabled && channelEnabled

    fun shouldPost(
        enabled: Boolean,
        permissionGranted: Boolean,
        notificationsEnabled: Boolean,
        channelEnabled: Boolean,
        studiedToday: Boolean,
    ): Boolean = canSchedule(enabled, permissionGranted, notificationsEnabled, channelEnabled) && !studiedToday

    fun decide(
        enabled: Boolean,
        permissionGranted: Boolean,
        notificationsEnabled: Boolean,
        channelEnabled: Boolean,
        studiedToday: Boolean,
    ): ReminderDecision {
        val schedule = canSchedule(enabled, permissionGranted, notificationsEnabled, channelEnabled)
        return ReminderDecision(
            post = schedule && !studiedToday,
            reschedule = schedule,
        )
    }
}
