package com.kimi.reminderapp.ui.edit

/**
 * Pure state machine for a single editor visit. [shouldLoad] is false while the same task is open
 * with no pending completion, so an in-progress draft survives a configuration change. A pending
 * completion forces the next load to reset, which is what lets the editor reopen clean instead of
 * re-firing a stale completion event and closing immediately. An explicit Back/Cancel calls
 * [discarded], which forgets the visit so the next open reloads from the database and the unsaved
 * draft is dropped.
 */
data class EditorSession(
    val hasLoaded: Boolean = false,
    val loadedTaskId: Long? = null,
    val completionPending: Boolean = false,
) {
    fun shouldLoad(requestedTaskId: Long?): Boolean =
        !hasLoaded || loadedTaskId != requestedTaskId || completionPending

    fun loaded(requestedTaskId: Long?): EditorSession =
        copy(hasLoaded = true, loadedTaskId = requestedTaskId, completionPending = false)

    fun completed(): EditorSession = copy(completionPending = true)

    fun discarded(): EditorSession = EditorSession()
}
