package com.kimi.reminderapp.onboarding

import android.os.Build

/**
 * Ordered by severity: blocking delivery issues first, then the two informational warnings. The
 * order is the single source of truth for how the health card renders its rows.
 */
enum class OnboardingPrompt(val isWarning: Boolean = false) {
    NOTIFICATIONS,
    REMINDER_CHANNEL,
    REMINDER_CHANNEL_FGS,
    EXACT_ALARMS,
    FULL_SCREEN_INTENT,
    BATTERY_OPTIMIZATION,
    RINGER(isWarning = true),
    ALARM_VOLUME(isWarning = true),
}

data class PermissionSnapshot(
    val notificationsGranted: Boolean,
    val exactAlarmsAllowed: Boolean,
    val batteryOptimizationsIgnored: Boolean,
    val reminderChannelEnabled: Boolean = true,
    val reminderFgsChannelEnabled: Boolean = true,
    val fullScreenIntentAllowed: Boolean = true,
    val ringerSilentOrVibrate: Boolean = false,
    val alarmVolumeZero: Boolean = false,
)

/** How many times the user deferred the card, and which blockers were known then. */
data class SnoozeState(
    val snoozedUntilMillis: Long? = null,
    val snoozedPrompts: Set<OnboardingPrompt> = emptySet(),
    val snoozeCount: Int = 0,
)

data class OnboardingState(
    val issues: List<OnboardingPrompt> = emptyList(),
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
) {
    val isEmpty: Boolean get() = issues.isEmpty()

    // Derived for call sites that predate the ordered issue list.
    val showNotificationPrompt: Boolean get() = OnboardingPrompt.NOTIFICATIONS in issues
    val showExactAlarmPrompt: Boolean get() = OnboardingPrompt.EXACT_ALARMS in issues
    val showBatteryHint: Boolean get() = OnboardingPrompt.BATTERY_OPTIMIZATION in issues
}

object PermissionOnboarding {
    /** Re-ask roughly three days after "Remind me later". */
    const val SNOOZE_DURATION_MILLIS = 3L * 24 * 60 * 60 * 1000

    /** Stop auto-resurfacing after this many defers unless a new blocker appears. */
    const val MAX_AUTOMATIC_SNOOZES = 3

    private val ORDER = OnboardingPrompt.entries.toList()

    fun neededPrompts(snapshot: PermissionSnapshot, sdkInt: Int): Set<OnboardingPrompt> = buildSet {
        if (!snapshot.notificationsGranted) add(OnboardingPrompt.NOTIFICATIONS)
        if (!snapshot.reminderChannelEnabled) add(OnboardingPrompt.REMINDER_CHANNEL)
        if (!snapshot.reminderFgsChannelEnabled) add(OnboardingPrompt.REMINDER_CHANNEL_FGS)
        if (sdkInt >= Build.VERSION_CODES.S && !snapshot.exactAlarmsAllowed) {
            add(OnboardingPrompt.EXACT_ALARMS)
        }
        if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !snapshot.fullScreenIntentAllowed) {
            add(OnboardingPrompt.FULL_SCREEN_INTENT)
        }
        if (!snapshot.batteryOptimizationsIgnored) add(OnboardingPrompt.BATTERY_OPTIMIZATION)
        if (snapshot.ringerSilentOrVibrate) add(OnboardingPrompt.RINGER)
        if (snapshot.alarmVolumeZero) add(OnboardingPrompt.ALARM_VOLUME)
    }

    /**
     * Which blockers to surface now given an active defer a new blocker wins: if a check that was
     * fine when the user deferred is now failing, the card returns immediately even mid-window.
     * After [maxSnoozes] defers the card stops auto-resurfacing entirely.
     */
    fun visiblePrompts(
        needed: Set<OnboardingPrompt>,
        snooze: SnoozeState,
        now: Long,
        maxSnoozes: Int = MAX_AUTOMATIC_SNOOZES,
    ): Set<OnboardingPrompt> {
        if (needed.isEmpty()) return emptySet()
        if ((needed - snooze.snoozedPrompts).isNotEmpty()) return needed
        val until = snooze.snoozedUntilMillis
        if (until != null && now < until) return emptySet()
        return if (snooze.snoozeCount >= maxSnoozes) emptySet() else needed
    }

    fun evaluate(
        snapshot: PermissionSnapshot,
        sdkInt: Int,
        dismissed: Set<OnboardingPrompt> = emptySet(),
    ): OnboardingState = stateFor(neededPrompts(snapshot, sdkInt) - dismissed, sdkInt)

    fun evaluate(
        snapshot: PermissionSnapshot,
        sdkInt: Int,
        snooze: SnoozeState,
        now: Long,
    ): OnboardingState = stateFor(
        visiblePrompts(neededPrompts(snapshot, sdkInt), snooze, now),
        sdkInt,
    )

    private fun stateFor(needed: Set<OnboardingPrompt>, sdkInt: Int): OnboardingState {
        val blocking = ORDER.filter { !it.isWarning && isApplicable(it, sdkInt) }
        val blockingNeeded = needed.count { !it.isWarning && isApplicable(it, sdkInt) }
        return OnboardingState(
            issues = ORDER.filter { it in needed },
            progressDone = blocking.size - blockingNeeded,
            progressTotal = blocking.size,
        )
    }

    private fun isApplicable(prompt: OnboardingPrompt, sdkInt: Int): Boolean = when (prompt) {
        OnboardingPrompt.EXACT_ALARMS -> sdkInt >= Build.VERSION_CODES.S
        OnboardingPrompt.FULL_SCREEN_INTENT -> sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        else -> true
    }
}
