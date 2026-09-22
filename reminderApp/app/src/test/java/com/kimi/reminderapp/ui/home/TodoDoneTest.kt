package com.kimi.reminderapp.ui.home

import com.kimi.reminderapp.data.local.TodoCompletionRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TodoDoneTest {
    private fun completion(
        taskId: Long,
        hasOpen: Boolean,
        hasTerminal: Boolean,
    ): TodoCompletionRow = TodoCompletionRow(taskId, hasOpen, hasTerminal)

    @Test
    fun terminalWithoutOpenOccurrenceIsDone() {
        val done = doneTodoTaskIds(listOf(completion(1, hasOpen = false, hasTerminal = true)))
        assertTrue(1L in done)
    }

    @Test
    fun ghostPendingOccurrenceKeepsTodoUndone() {
        val done = doneTodoTaskIds(listOf(completion(1, hasOpen = true, hasTerminal = true)))
        assertTrue(done.isEmpty())
    }

    @Test
    fun pendingOnlyIsNotDone() {
        val done = doneTodoTaskIds(listOf(completion(2, hasOpen = true, hasTerminal = false)))
        assertTrue(done.isEmpty())
    }

    @Test
    fun skippedCountsAsDone() {
        val done = doneTodoTaskIds(listOf(completion(3, hasOpen = false, hasTerminal = true)))
        assertEquals(setOf(3L), done)
    }

    @Test
    fun expiredWithoutTerminalIsNotDone() {
        val done = doneTodoTaskIds(listOf(completion(4, hasOpen = false, hasTerminal = false)))
        assertTrue(done.isEmpty())
    }
}
