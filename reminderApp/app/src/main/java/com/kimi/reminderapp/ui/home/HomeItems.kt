package com.kimi.reminderapp.ui.home

import com.kimi.reminderapp.data.local.MissedDoseRow
import com.kimi.reminderapp.data.local.OccurrenceEntity
import com.kimi.reminderapp.data.local.OccurrenceStatus
import com.kimi.reminderapp.data.local.TaskEntity
import com.kimi.reminderapp.data.local.TodoCompletionRow
import com.kimi.reminderapp.domain.DoseWindow
import com.kimi.reminderapp.domain.TodoChip
import com.kimi.reminderapp.domain.TodoChips
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

data class DailyItemUi(
    val taskId: Long,
    val occurrenceId: Long?,
    val title: String,
    val timeLabel: String?,
    val status: OccurrenceStatus,
    val progress: Float?,
    val withinWindow: Boolean,
    val overdue: Boolean,
    val upcoming: Boolean,
    val scheduledAt: Long? = null,
)

data class TodoItemUi(
    val taskId: Long,
    val title: String,
    val chip: TodoChip?,
    val done: Boolean = false,
)

/** The earliest still-pending dose for today, used by the compact "Next:" line. */
data class NextDose(
    val title: String,
    val timeLabel: String,
)

/** A prior-day pending dose formatted for the Home "missed" section. */
data class MissedDoseUi(
    val occurrenceId: Long,
    val taskId: Long,
    val title: String,
    val dateLabel: String,
)

/**
 * Today's daily progress. "Done" is `TAKEN` only: a skipped or expired dose is terminal but not
 * done, so it counts in [pending] together with still-`PENDING` rows. Both the check-in card and
 * the daily-review summary use this same definition.
 */
data class DailyProgress(
    val done: Int,
    val pending: Int,
) {
    val total: Int get() = done + pending
}

internal fun List<DailyItemUi>.toDailyProgress(): DailyProgress {
    val done = count { it.status == OccurrenceStatus.TAKEN }
    return DailyProgress(done = done, pending = size - done)
}

/** The soonest still-pending dose (an overdue one counts as "next" — it is the most urgent). */
internal fun List<DailyItemUi>.nextDose(): NextDose? {
    val next = filter { it.status == OccurrenceStatus.PENDING && it.scheduledAt != null }
        .minByOrNull { it.scheduledAt!! } ?: return null
    val time = next.timeLabel ?: return null
    return NextDose(title = next.title, timeLabel = time)
}

internal fun List<MissedDoseRow>.toMissedUi(zone: ZoneId): List<MissedDoseUi> = map { row ->
    MissedDoseUi(
        occurrenceId = row.occurrenceId,
        taskId = row.taskId,
        title = row.title,
        dateLabel = row.occurrenceDate.format(dateFormatter()),
    )
}

private fun timeFormatter(): DateTimeFormatter =
    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault())

private fun dateFormatter(): DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault())

internal fun List<TaskEntity>.toDailyItems(
    occurrences: List<OccurrenceEntity>,
    now: Long,
): List<DailyItemUi> {
    val byTask = occurrences.associateBy { it.taskId }
    return map { task ->
        val occurrence = byTask[task.id]
        val scheduledAt = occurrence?.scheduledAt
        val windowMinutes = task.repeatIntervalMinutes
        val atMillis = occurrence?.completedAt ?: now
        DailyItemUi(
            taskId = task.id,
            occurrenceId = occurrence?.id,
            title = task.title,
            timeLabel = scheduledAt?.let(::formatTime),
            status = occurrence?.status ?: OccurrenceStatus.PENDING,
            progress = scheduledAt?.let { DoseWindow.progress(it, windowMinutes, atMillis) },
            withinWindow = scheduledAt?.let { DoseWindow.isWithinWindow(it, windowMinutes, atMillis) }
                ?: true,
            overdue = occurrence?.status == OccurrenceStatus.PENDING &&
                scheduledAt != null &&
                DoseWindow.isOverdue(scheduledAt, windowMinutes, now),
            upcoming = occurrence?.status == OccurrenceStatus.PENDING &&
                scheduledAt != null &&
                now < scheduledAt,
            scheduledAt = scheduledAt,
        )
    }
}

internal fun List<TaskEntity>.toTodoItems(
    completion: List<TodoCompletionRow>,
    today: LocalDate,
    zone: ZoneId,
): List<TodoItemUi> {
    val doneTaskIds = doneTodoTaskIds(completion)
    return map { task ->
        TodoItemUi(
            taskId = task.id,
            title = task.title,
            chip = TodoChips.classify(task.dueAt, task.softDueAt, today, zone),
            done = task.id in doneTaskIds,
        )
    }
}

/**
 * A To Do counts as done only when it has a terminal occurrence and no open occurrence. An open
 * occurrence always wins so a stray PENDING row cannot be hidden behind a completed one.
 */
internal fun doneTodoTaskIds(completion: List<TodoCompletionRow>): Set<Long> =
    completion.filter { it.hasTerminal && !it.hasOpen }.map { it.taskId }.toSet()

private fun formatTime(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalTime().format(timeFormatter())
