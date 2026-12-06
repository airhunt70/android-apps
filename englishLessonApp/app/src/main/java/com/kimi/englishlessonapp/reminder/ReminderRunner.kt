package com.kimi.englishlessonapp.reminder

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * The side-effecting half of the reminder, kept separate from Android so its orchestration
 * (decide → post → reschedule) is unit-tested with fakes. The worker is the only production caller.
 */
object ReminderRunner {

    data class Inputs(
        val enabled: Boolean,
        val permissionGranted: Boolean,
        val notificationsEnabled: Boolean,
        val channelEnabled: Boolean,
        val studiedToday: Boolean,
        val reminderTime: LocalTime,
        val now: Instant,
        val zone: ZoneId,
    )

    suspend fun run(
        inputs: Inputs,
        post: suspend () -> Boolean,
        reschedule: (LocalTime) -> Unit,
    ): ReminderDecision {
        val decision = ReminderPolicy.decide(
            enabled = inputs.enabled,
            permissionGranted = inputs.permissionGranted,
            notificationsEnabled = inputs.notificationsEnabled,
            channelEnabled = inputs.channelEnabled,
            studiedToday = inputs.studiedToday,
        )
        if (decision.post) post()
        if (decision.reschedule) reschedule(inputs.reminderTime)
        return decision
    }
}
