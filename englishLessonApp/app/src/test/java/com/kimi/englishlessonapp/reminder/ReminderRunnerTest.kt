package com.kimi.englishlessonapp.reminder

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderRunnerTest {

    private fun inputs(
        enabled: Boolean = true,
        permissionGranted: Boolean = true,
        notificationsEnabled: Boolean = true,
        channelEnabled: Boolean = true,
        studiedToday: Boolean = false,
    ) = ReminderRunner.Inputs(
        enabled = enabled,
        permissionGranted = permissionGranted,
        notificationsEnabled = notificationsEnabled,
        channelEnabled = channelEnabled,
        studiedToday = studiedToday,
        reminderTime = LocalTime.of(19, 0),
        now = Instant.parse("2026-09-14T08:00:00Z"),
        zone = ZoneId.of("Europe/Warsaw"),
    )

    @Test
    fun postsAndReschedulesWhenAllGatesPass() = runTest {
        var posted = 0
        val scheduled = mutableListOf<LocalTime>()

        val decision = ReminderRunner.run(
            inputs = inputs(),
            post = { posted++; true },
            reschedule = { scheduled += it },
        )

        assertTrue(decision.post)
        assertEquals(1, posted)
        assertEquals(listOf(LocalTime.of(19, 0)), scheduled)
    }

    @Test
    fun aStudyTodaySkipsThePostButKeepsTheChain() = runTest {
        var posted = 0
        var reschedules = 0

        val decision = ReminderRunner.run(
            inputs = inputs(studiedToday = true),
            post = { posted++; true },
            reschedule = { reschedules++ },
        )

        assertFalse(decision.post)
        assertEquals(0, posted)
        assertEquals(1, reschedules)
    }

    @Test
    fun disabledCancelsTheChainAndPostsNothing() = runTest {
        var posted = 0
        var reschedules = 0

        val decision = ReminderRunner.run(
            inputs = inputs(enabled = false),
            post = { posted++; true },
            reschedule = { reschedules++ },
        )

        assertFalse(decision.post)
        assertFalse(decision.reschedule)
        assertEquals(0, posted)
        assertEquals(0, reschedules)
    }
}
