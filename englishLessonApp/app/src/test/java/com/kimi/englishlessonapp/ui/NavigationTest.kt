package com.kimi.englishlessonapp.ui

import com.kimi.englishlessonapp.prefs.UserPreferences
import com.kimi.englishlessonapp.reminder.Notifications
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationTest {

    @Test
    fun learnersLandOnReview() {
        assertEquals(AppTab.REVIEW, defaultTabForRole(UserPreferences.ROLE_LEARNER))
    }

    @Test
    fun teachersLandOnHome() {
        assertEquals(AppTab.HOME, defaultTabForRole(UserPreferences.ROLE_TEACHER))
    }

    @Test
    fun aReminderDeepLinkOpensReview() {
        assertEquals(AppTab.REVIEW, tabForDeepLink(Notifications.TAB_REVIEW))
    }

    @Test
    fun anUnknownOrMissingDeepLinkLandsNowhere() {
        assertNull(tabForDeepLink(null))
        assertNull(tabForDeepLink("SOMETHING_ELSE"))
    }

    @Test
    fun everyReminderTapRaisesTheEventIdSoARepeatTapReRoutes() {
        val router = DeepLinkRouter()

        assertTrue(router.onTap(Notifications.TAB_REVIEW))
        val first = router.current!!
        assertEquals(AppTab.REVIEW, first.tab)

        assertTrue(router.onTap(Notifications.TAB_REVIEW))
        val second = router.current!!

        assertEquals(AppTab.REVIEW, second.tab)
        assertNotEquals(first, second)
        assertTrue(second.eventId > first.eventId)
    }

    @Test
    fun anUnknownDeepLinkProducesNoEvent() {
        val router = DeepLinkRouter()

        assertFalse(router.onTap("SOMETHING_ELSE"))
        assertNull(router.current)
    }

    @Test
    fun onboardingIsShownUntilItIsComplete() {
        assertTrue(shouldShowOnboarding(onboardingComplete = false))
        assertFalse(shouldShowOnboarding(onboardingComplete = true))
    }
}
