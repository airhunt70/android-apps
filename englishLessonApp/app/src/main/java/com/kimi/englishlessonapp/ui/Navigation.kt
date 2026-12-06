package com.kimi.englishlessonapp.ui

import com.kimi.englishlessonapp.prefs.UserPreferences
import com.kimi.englishlessonapp.reminder.Notifications

/** Bottom-nav destinations (SPEC "Navigation": Home · Review · Settings). */
enum class AppTab(val glyph: String) {
    HOME("\u2302"),
    REVIEW("\u21BB"),
    SETTINGS("\u2699"),
}

/**
 * Role-appropriate landing tab: **Learners review first** (the due queue is the habit), **Teachers
 * land on lessons** (they run the lesson). Pure so the routing rule is unit-tested.
 */
fun defaultTabForRole(role: String): AppTab =
    if (role == UserPreferences.ROLE_TEACHER) AppTab.HOME else AppTab.REVIEW

/** Maps the daily-reminder deep-link extra to a tab; unknown/absent extras land nowhere. */
fun tabForDeepLink(extra: String?): AppTab? = when (extra) {
    Notifications.TAB_REVIEW -> AppTab.REVIEW
    else -> null
}

/** Onboarding is shown exactly until the user has chosen a role (SPEC "Onboarding & roles"). */
fun shouldShowOnboarding(onboardingComplete: Boolean): Boolean = !onboardingComplete

/**
 * A reminder tap that should open [tab]. [eventId] increases on every tap so tapping the
 * notification **again** re-routes even when the destination string is unchanged (F3).
 */
data class DeepLinkEvent(val tab: AppTab, val eventId: Long)

/**
 * Turns reminder taps into monotonic navigation events. `LessonApp` keys its routing effect on
 * [DeepLinkEvent.eventId], so a repeat tap to the same tab is still a new event (F3).
 */
class DeepLinkRouter(private val map: (String?) -> AppTab? = ::tabForDeepLink) {
    var current: DeepLinkEvent? = null
        private set

    private var eventId = 0L

    /** Records a tap; returns `true` when it produced a navigation event. */
    fun onTap(extra: String?): Boolean {
        val tab = map(extra) ?: return false
        eventId += 1
        current = DeepLinkEvent(tab, eventId)
        return true
    }
}
