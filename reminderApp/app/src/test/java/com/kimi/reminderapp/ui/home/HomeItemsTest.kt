package com.kimi.reminderapp.ui.home

import com.kimi.reminderapp.data.local.ListKind
import com.kimi.reminderapp.data.local.MissedDoseRow
import com.kimi.reminderapp.data.local.NagPolicy
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.data.local.ScheduleType
import com.kimi.reminderapp.data.local.TaskEntity
import com.kimi.reminderapp.data.local.TodoCompletionRow
import com.kimi.reminderapp.domain.TodoChip
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeItemsTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 9, 12)
    private val noon = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private val hour = 3_600_000L

    private fun dailyTask(id: Long, intervalMinutes: Int = 120): TaskEntity = TaskEntity(
        id = id,
        title = "Daily $id",
        listKind = ListKind.DAILY,
        scheduleType = ScheduleType.RECURRING,
        nagPolicy = NagPolicy.REPEAT_UNTIL_DONE,
        repeatIntervalMinutes = intervalMinutes,
        createdAt = 0,
    )

    private fun todoTask(id: Long, dueAt: Long? = null, softDueAt: Long? = null): TaskEntity =
        TaskEntity(
            id = id,
            title = "Todo $id",
            listKind = ListKind.TODO,
            scheduleType = ScheduleType.ONE_SHOT,
            nagPolicy = if (dueAt != null) NagPolicy.ON_DUE else NagPolicy.NONE,
            dueAt = dueAt,
            softDueAt = softDueAt,
            createdAt = 0,
        )

    private fun occurrence(
        id: Long,
        taskId: Long,
        status: OccurrenceStatus = OccurrenceStatus.PENDING,
        scheduledAt: Long? = null,
    ): OccurrenceEntity = OccurrenceEntity(
        id = id,
        taskId = taskId,
        occurrenceDate = today,
        scheduledAt = scheduledAt,
        status = status,
        createdAt = 0,
    )

    @Test
    fun dailyItemUsesOccurrenceStatusAndId() {
        val items = listOf(dailyTask(1)).toDailyItems(
            listOf(occurrence(10, 1, OccurrenceStatus.TAKEN, noon - hour)),
            noon,
        )
        assertEquals(1, items.size)
        assertEquals(10L, items[0].occurrenceId)
        assertEquals(OccurrenceStatus.TAKEN, items[0].status)
        assertFalse(items[0].overdue)
        assertFalse(items[0].upcoming)
    }

    @Test
    fun dailyItemWithoutOccurrenceIsPending() {
        val items = listOf(dailyTask(1)).toDailyItems(emptyList(), noon)
        assertNull(items[0].occurrenceId)
        assertEquals(OccurrenceStatus.PENDING, items[0].status)
    }

    @Test
    fun dailyItemPastItsWindowIsOverdue() {
        val items = listOf(dailyTask(1, intervalMinutes = 120)).toDailyItems(
            listOf(occurrence(10, 1, OccurrenceStatus.PENDING, noon - 3 * hour)),
            noon,
        )
        assertTrue(items[0].overdue)
        assertFalse(items[0].upcoming)
        assertFalse(items[0].withinWindow)
    }

    @Test
    fun dailyItemAheadOfScheduleIsUpcoming() {
        val items = listOf(dailyTask(1)).toDailyItems(
            listOf(occurrence(10, 1, OccurrenceStatus.PENDING, noon + hour)),
            noon,
        )
        assertTrue(items[0].upcoming)
        assertFalse(items[0].overdue)
        assertTrue(items[0].withinWindow)
    }

    @Test
    fun dailyProgressCountsOnlyTakenAsDone() {
        val items = listOf(dailyTask(1), dailyTask(2), dailyTask(3), dailyTask(4)).toDailyItems(
            listOf(
                occurrence(10, 1, OccurrenceStatus.TAKEN, noon),
                occurrence(11, 2, OccurrenceStatus.SKIPPED, noon),
                occurrence(12, 3, OccurrenceStatus.EXPIRED, noon),
            ),
            noon,
        )

        val progress = items.toDailyProgress()

        assertEquals(1, progress.done)
        assertEquals(3, progress.pending)
        assertEquals(4, progress.total)
    }

    @Test
    fun todoItemIsDoneWhenOccurrenceIsTerminal() {
        val items = listOf(todoTask(1)).toTodoItems(
            listOf(TodoCompletionRow(taskId = 1, hasOpen = false, hasTerminal = true)),
            today,
            zone,
        )
        assertTrue(items[0].done)
    }

    @Test
    fun todoItemIsUndoneWhileAnOccurrenceIsOpen() {
        val items = listOf(todoTask(1)).toTodoItems(
            listOf(TodoCompletionRow(taskId = 1, hasOpen = true, hasTerminal = true)),
            today,
            zone,
        )
        assertFalse(items[0].done)
    }

    @Test
    fun todoItemClassifiesHardDueChip() {
        val dueToday = today.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val items = listOf(todoTask(1, dueAt = dueToday)).toTodoItems(emptyList(), today, zone)
        assertEquals(TodoChip.DUE_TODAY, items[0].chip)
    }

    @Test
    fun todoItemClassifiesSoftDueChip() {
        val soon = today.plusDays(3).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val items = listOf(todoTask(1, softDueAt = soon)).toTodoItems(emptyList(), today, zone)
        assertEquals(TodoChip.AIM_THIS_WEEK, items[0].chip)
    }

    @Test
    fun nextDosePicksTheSoonestPendingItem() {
        val items = listOf(dailyTask(1), dailyTask(2)).toDailyItems(
            listOf(
                occurrence(10, 1, OccurrenceStatus.PENDING, noon + 2 * hour),
                occurrence(11, 2, OccurrenceStatus.PENDING, noon + hour),
            ),
            noon,
        )

        assertEquals("Daily 2", items.nextDose()?.title)
    }

    @Test
    fun nextDoseIgnoresTakenItems() {
        val items = listOf(dailyTask(1), dailyTask(2)).toDailyItems(
            listOf(
                occurrence(10, 1, OccurrenceStatus.TAKEN, noon),
                occurrence(11, 2, OccurrenceStatus.PENDING, noon + 2 * hour),
            ),
            noon,
        )

        assertEquals("Daily 2", items.nextDose()?.title)
    }

    @Test
    fun nextDoseIsNullWhenNothingIsPending() {
        val items = listOf(dailyTask(1)).toDailyItems(
            listOf(occurrence(10, 1, OccurrenceStatus.TAKEN, noon)),
            noon,
        )

        assertNull(items.nextDose())
        assertNull(emptyList<DailyItemUi>().nextDose())
    }

    @Test
    fun missedDosesMapToForgivingUi() {
        val rows = listOf(
            MissedDoseRow(
                occurrenceId = 10,
                taskId = 1,
                title = "Vitamin D",
                occurrenceDate = LocalDate.of(2026, 9, 11),
                scheduledAt = null,
            ),
            MissedDoseRow(
                occurrenceId = 9,
                taskId = 1,
                title = "Vitamin D",
                occurrenceDate = LocalDate.of(2026, 9, 10),
                scheduledAt = null,
            ),
        )

        val expectedDate = LocalDate.of(2026, 9, 11).format(
            DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()),
        )
        val ui = rows.toMissedUi(zone)

        assertEquals(2, ui.size)
        assertEquals(listOf(10L, 9L), ui.map { it.occurrenceId })
        assertEquals("Vitamin D", ui[0].title)
        assertEquals(expectedDate, ui[0].dateLabel)
    }

    @Test
    fun timeAndDateFollowThePolishDeviceLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("pl"))
            val at = today.atTime(14, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

            val items = listOf(dailyTask(1)).toDailyItems(
                listOf(occurrence(10, 1, OccurrenceStatus.PENDING, at)),
                at,
            )
            assertEquals("14:30", items[0].timeLabel)

            val rows = listOf(
                MissedDoseRow(
                    occurrenceId = 10,
                    taskId = 1,
                    title = "Witamina D",
                    occurrenceDate = LocalDate.of(2026, 9, 11),
                    scheduledAt = null,
                ),
            )
            val expected = LocalDate.of(2026, 9, 11).format(
                DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                    .withLocale(Locale.forLanguageTag("pl")),
            )
            val dateLabel = rows.toMissedUi(zone)[0].dateLabel
            assertEquals(expected, dateLabel)
            assertTrue("expected Polish month name, was $dateLabel", dateLabel.contains("wrz"))
        } finally {
            Locale.setDefault(previous)
        }
    }
}
