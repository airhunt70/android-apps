package com.kimi.reminderapp.ui.edit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorSessionTest {
    @Test
    fun firstOpenLoads() {
        assertTrue(EditorSession().shouldLoad(requestedTaskId = null))
        assertTrue(EditorSession().shouldLoad(requestedTaskId = 7L))
    }

    @Test
    fun configChangeKeepsUnsavedDraft() {
        val session = EditorSession().loaded(requestedTaskId = 7L)
        assertFalse(session.shouldLoad(requestedTaskId = 7L))
    }

    @Test
    fun switchingTasksReloads() {
        val session = EditorSession().loaded(requestedTaskId = 7L)
        assertTrue(session.shouldLoad(requestedTaskId = 8L))
        assertTrue(session.shouldLoad(requestedTaskId = null))
    }

    @Test
    fun reopeningAfterCompletionReloadsInsteadOfAutoClosing() {
        val session = EditorSession().loaded(requestedTaskId = 7L).completed()
        assertTrue(session.shouldLoad(requestedTaskId = 7L))
    }

    @Test
    fun loadingClearsPendingCompletion() {
        val reopened = EditorSession().loaded(requestedTaskId = 7L).completed().loaded(requestedTaskId = 7L)
        assertFalse(reopened.completionPending)
        assertFalse(reopened.shouldLoad(requestedTaskId = 7L))
    }

    @Test
    fun explicitBackDiscardsDraftSoReopenReloads() {
        val session = EditorSession().loaded(requestedTaskId = 7L)
        assertFalse(session.shouldLoad(requestedTaskId = 7L))
        assertTrue(session.discarded().shouldLoad(requestedTaskId = 7L))
    }
}
