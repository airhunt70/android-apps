package com.kimi.reminderapp.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionOnboardingTest {
    private val allGranted = PermissionSnapshot(
        notificationsGranted = true,
        exactAlarmsAllowed = true,
        batteryOptimizationsIgnored = true,
    )

    private val api30 = 30
    private val api32 = 32
    private val api33 = 33
    private val api34 = 34
    private val api36 = 36

    @Test
    fun allGrantedNeedsNothing() {
        assertEquals(emptySet<OnboardingPrompt>(), PermissionOnboarding.neededPrompts(allGranted, api36))
    }

    @Test
    fun allDeniedNeedsEveryPrompt() {
        val snapshot = PermissionSnapshot(
            notificationsGranted = false,
            exactAlarmsAllowed = false,
            batteryOptimizationsIgnored = false,
        )
        assertEquals(
            setOf(
                OnboardingPrompt.NOTIFICATIONS,
                OnboardingPrompt.EXACT_ALARMS,
                OnboardingPrompt.BATTERY_OPTIMIZATION,
            ),
            PermissionOnboarding.neededPrompts(snapshot, api36),
        )
    }

    @Test
    fun missingNotificationOnlyNeedsNotificationPrompt() {
        val state = PermissionOnboarding.evaluate(
            allGranted.copy(notificationsGranted = false),
            api36,
        )
        assertTrue(state.showNotificationPrompt)
        assertFalse(state.showExactAlarmPrompt)
        assertFalse(state.showBatteryHint)
        assertFalse(state.isEmpty)
    }

    @Test
    fun missingExactAlarmOnlyNeedsExactAlarmPrompt() {
        val state = PermissionOnboarding.evaluate(allGranted.copy(exactAlarmsAllowed = false), api36)
        assertFalse(state.showNotificationPrompt)
        assertTrue(state.showExactAlarmPrompt)
        assertFalse(state.showBatteryHint)
    }

    @Test
    fun missingBatteryOnlyNeedsBatteryHint() {
        val state = PermissionOnboarding.evaluate(
            allGranted.copy(batteryOptimizationsIgnored = false),
            api36,
        )
        assertFalse(state.showNotificationPrompt)
        assertFalse(state.showExactAlarmPrompt)
        assertTrue(state.showBatteryHint)
    }

    @Test
    fun allGrantedStateIsEmpty() {
        assertTrue(PermissionOnboarding.evaluate(allGranted, api36).isEmpty)
    }

    @Test
    fun dismissedPromptIsHidden() {
        val snapshot = PermissionSnapshot(
            notificationsGranted = false,
            exactAlarmsAllowed = false,
            batteryOptimizationsIgnored = false,
        )
        val state = PermissionOnboarding.evaluate(
            snapshot,
            api36,
            dismissed = setOf(OnboardingPrompt.NOTIFICATIONS),
        )
        assertFalse(state.showNotificationPrompt)
        assertTrue(state.showExactAlarmPrompt)
        assertTrue(state.showBatteryHint)
    }

    @Test
    fun dismissingOnePromptLeavesOthersVisible() {
        val snapshot = PermissionSnapshot(
            notificationsGranted = false,
            exactAlarmsAllowed = true,
            batteryOptimizationsIgnored = false,
        )
        val state = PermissionOnboarding.evaluate(
            snapshot,
            api36,
            dismissed = setOf(OnboardingPrompt.BATTERY_OPTIMIZATION),
        )
        assertTrue(state.showNotificationPrompt)
        assertFalse(state.showBatteryHint)
    }

    @Test
    fun dismissingAllNeededMakesStateEmpty() {
        val snapshot = PermissionSnapshot(
            notificationsGranted = true,
            exactAlarmsAllowed = false,
            batteryOptimizationsIgnored = false,
        )
        val state = PermissionOnboarding.evaluate(
            snapshot,
            api36,
            dismissed = setOf(
                OnboardingPrompt.EXACT_ALARMS,
                OnboardingPrompt.BATTERY_OPTIMIZATION,
            ),
        )
        assertTrue(state.isEmpty)
    }

    @Test
    fun api30ChecksAppNotificationsAndBatteryButNotExactAlarms() {
        val snapshot = PermissionSnapshot(
            notificationsGranted = false,
            exactAlarmsAllowed = false,
            batteryOptimizationsIgnored = false,
        )
        assertEquals(
            setOf(OnboardingPrompt.NOTIFICATIONS, OnboardingPrompt.BATTERY_OPTIMIZATION),
            PermissionOnboarding.neededPrompts(snapshot, api30),
        )
    }

    @Test
    fun api30StateShowsNotificationAndBattery() {
        val snapshot = PermissionSnapshot(
            notificationsGranted = false,
            exactAlarmsAllowed = false,
            batteryOptimizationsIgnored = false,
        )
        val state = PermissionOnboarding.evaluate(snapshot, api30)
        assertTrue(state.showNotificationPrompt)
        assertFalse(state.showExactAlarmPrompt)
        assertTrue(state.showBatteryHint)
    }

    @Test
    fun api32NeedsNotificationAndExactAlarm() {
        val snapshot = PermissionSnapshot(
            notificationsGranted = false,
            exactAlarmsAllowed = false,
            batteryOptimizationsIgnored = true,
        )
        assertEquals(
            setOf(OnboardingPrompt.NOTIFICATIONS, OnboardingPrompt.EXACT_ALARMS),
            PermissionOnboarding.neededPrompts(snapshot, api32),
        )
    }

    @Test
    fun api33NeedsNotificationButNoExactAlarmShortcut() {
        val snapshot = PermissionSnapshot(
            notificationsGranted = false,
            exactAlarmsAllowed = true,
            batteryOptimizationsIgnored = true,
        )
        assertEquals(
            setOf(OnboardingPrompt.NOTIFICATIONS),
            PermissionOnboarding.neededPrompts(snapshot, api33),
        )
    }

    @Test
    fun disabledReminderChannelIsItsOwnPrompt() {
        val snapshot = allGranted.copy(reminderChannelEnabled = false)
        assertEquals(
            setOf(OnboardingPrompt.REMINDER_CHANNEL),
            PermissionOnboarding.neededPrompts(snapshot, api36),
        )
        val state = PermissionOnboarding.evaluate(snapshot, api36)
        assertFalse(state.showNotificationPrompt)
        assertTrue(OnboardingPrompt.REMINDER_CHANNEL in state.issues)
    }

    @Test
    fun disabledFgsChannelIsSurfacedSeparately() {
        val snapshot = allGranted.copy(reminderFgsChannelEnabled = false)
        assertEquals(
            setOf(OnboardingPrompt.REMINDER_CHANNEL_FGS),
            PermissionOnboarding.neededPrompts(snapshot, api36),
        )
    }

    @Test
    fun fullScreenIntentIsApiGated() {
        val snapshot = allGranted.copy(fullScreenIntentAllowed = false)
        assertTrue(PermissionOnboarding.neededPrompts(snapshot, api33).isEmpty())
        assertTrue(
            OnboardingPrompt.FULL_SCREEN_INTENT in
                PermissionOnboarding.neededPrompts(snapshot, api34),
        )
    }

    @Test
    fun ringerAndAlarmVolumeAreWarningLevel() {
        val snapshot = allGranted.copy(ringerSilentOrVibrate = true, alarmVolumeZero = true)
        assertEquals(
            setOf(OnboardingPrompt.RINGER, OnboardingPrompt.ALARM_VOLUME),
            PermissionOnboarding.neededPrompts(snapshot, api36),
        )
        assertTrue(OnboardingPrompt.RINGER.isWarning)
        assertTrue(OnboardingPrompt.ALARM_VOLUME.isWarning)
    }

    @Test
    fun issuesAreOrderedBySeverity() {
        val snapshot = allGranted.copy(
            notificationsGranted = false,
            reminderChannelEnabled = false,
            exactAlarmsAllowed = false,
            fullScreenIntentAllowed = false,
            batteryOptimizationsIgnored = false,
            ringerSilentOrVibrate = true,
            alarmVolumeZero = true,
        )
        val state = PermissionOnboarding.evaluate(snapshot, api36)
        assertEquals(
            listOf(
                OnboardingPrompt.NOTIFICATIONS,
                OnboardingPrompt.REMINDER_CHANNEL,
                OnboardingPrompt.EXACT_ALARMS,
                OnboardingPrompt.FULL_SCREEN_INTENT,
                OnboardingPrompt.BATTERY_OPTIMIZATION,
                OnboardingPrompt.RINGER,
                OnboardingPrompt.ALARM_VOLUME,
            ),
            state.issues,
        )
    }

    @Test
    fun progressCountsBlockingChecksOnly() {
        val snapshot = allGranted.copy(
            notificationsGranted = false,
            batteryOptimizationsIgnored = false,
            ringerSilentOrVibrate = true,
        )
        val state = PermissionOnboarding.evaluate(snapshot, api36)
        assertEquals(6, state.progressTotal)
        assertEquals(4, state.progressDone)
    }

    @Test
    fun visiblePromptsHiddenWhileSnoozed() {
        val needed = setOf(OnboardingPrompt.NOTIFICATIONS)
        val snooze = SnoozeState(
            snoozedUntilMillis = 1_000L,
            snoozedPrompts = needed,
            snoozeCount = 1,
        )
        assertTrue(PermissionOnboarding.visiblePrompts(needed, snooze, now = 500L).isEmpty())
    }

    @Test
    fun visiblePromptsResurfacesAfterTheWindow() {
        val needed = setOf(OnboardingPrompt.NOTIFICATIONS)
        val snooze = SnoozeState(
            snoozedUntilMillis = 1_000L,
            snoozedPrompts = needed,
            snoozeCount = 1,
        )
        assertEquals(needed, PermissionOnboarding.visiblePrompts(needed, snooze, now = 1_001L))
    }

    @Test
    fun visiblePromptsResurfacesOnANewBlocker() {
        val snooze = SnoozeState(
            snoozedUntilMillis = 1_000L,
            snoozedPrompts = setOf(OnboardingPrompt.NOTIFICATIONS),
            snoozeCount = 1,
        )
        val needed = setOf(OnboardingPrompt.NOTIFICATIONS, OnboardingPrompt.EXACT_ALARMS)
        assertEquals(needed, PermissionOnboarding.visiblePrompts(needed, snooze, now = 500L))
    }

    @Test
    fun visiblePromptsStopsAfterTheSnoozeCap() {
        val needed = setOf(OnboardingPrompt.NOTIFICATIONS)
        val snooze = SnoozeState(
            snoozedUntilMillis = 1_000L,
            snoozedPrompts = needed,
            snoozeCount = PermissionOnboarding.MAX_AUTOMATIC_SNOOZES,
        )
        assertTrue(PermissionOnboarding.visiblePrompts(needed, snooze, now = 2_000L).isEmpty())
    }

    @Test
    fun visiblePromptsWithNoSnoozeReturnsNeeded() {
        val needed = setOf(OnboardingPrompt.NOTIFICATIONS)
        assertEquals(needed, PermissionOnboarding.visiblePrompts(needed, SnoozeState(), now = 1L))
    }
}
