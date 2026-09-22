package com.kimi.reminderapp.notifications

import com.kimi.reminderapp.scheduling.AlarmScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationIdsTest {
    @Test
    fun notificationIdIsDeterministicPerOccurrence() {
        assertEquals(
            Notifications.notificationIdFor(1234L),
            Notifications.notificationIdFor(1234L),
        )
        assertEquals(1234, Notifications.notificationIdFor(1234L))
    }

    @Test
    fun notificationIdIsMaskedToAPositive31BitInt() {
        assertEquals(77, Notifications.notificationIdFor(0x1_0000_0000L or 77L))
        assertEquals(Int.MAX_VALUE, Notifications.notificationIdFor(-1L))
        assertTrue(Notifications.notificationIdFor(Long.MIN_VALUE) >= 0)
    }

    @Test
    fun alarmRequestCodeIsDeterministicAndMasked() {
        assertEquals(AlarmScheduler.requestCode(42L), AlarmScheduler.requestCode(42L))
        assertEquals(42, AlarmScheduler.requestCode(42L))
        assertEquals(77, AlarmScheduler.requestCode(0x1_0000_0000L or 77L))
        assertEquals(Int.MAX_VALUE, AlarmScheduler.requestCode(-1L))
    }

    @Test
    fun distinctOccurrencesProduceDistinctCodes() {
        // Ids within the 31-bit space must never alias each other.
        val ids = listOf(1L, 2L, 3L, 1_000L, 4_000_000L, 0x7FFF_FFFFL)
        assertEquals(ids.size, ids.map(Notifications::notificationIdFor).toSet().size)
        assertEquals(ids.size, ids.map(AlarmScheduler::requestCode).toSet().size)
    }

    @Test
    fun showIntentRequestCodeOccupiesItsOwnBandAboveNotificationCodes() {
        val ids = listOf(1L, 2L, 8L, 42L, 1_000L, 4_000_000L, 0x07FF_FFFFL)
        val codes = ids.map(AlarmScheduler::showIntentRequestCode)

        // Distinct per occurrence, and strictly above the largest packed notification code
        // ((24-bit id << 3) | 3-bit slot => at most 0x7FFFFFF) so the families never collide.
        assertEquals(ids.size, codes.toSet().size)
        val maxPackedNotificationCode = 0x07FFFFFF
        assertTrue(codes.all { it > maxPackedNotificationCode })
    }
}
