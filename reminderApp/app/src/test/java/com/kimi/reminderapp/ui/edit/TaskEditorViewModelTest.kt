package com.kimi.reminderapp.ui.edit

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.reminderapp.data.local.AppDatabase
import com.kimi.reminderapp.notifications.NotificationChannels
import com.kimi.reminderapp.recurringTask
import com.kimi.reminderapp.resetAppDatabase
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class TaskEditorViewModelTest {
    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        NotificationChannels.ensure(context)
        resetAppDatabase(context)
    }

    @After
    fun tearDown() {
        resetAppDatabase(context)
    }

    @Test
    fun deleteCompletesOncePerVisit() {
        val viewModel = TaskEditorViewModel(context)
        viewModel.load(taskId = null)
        assertEquals(0L, viewModel.state.completionToken)

        viewModel.delete()
        assertEquals(1L, viewModel.state.completionToken)

        viewModel.delete()
        assertEquals(1L, viewModel.state.completionToken)
    }

    @Test
    fun reopeningAfterCompletionKeepsTokenStableThenCompletesOnce() {
        val viewModel = TaskEditorViewModel(context)
        viewModel.load(taskId = null)
        viewModel.delete()
        assertEquals(1L, viewModel.state.completionToken)

        viewModel.load(taskId = null)
        assertEquals(1L, viewModel.state.completionToken)

        viewModel.delete()
        assertEquals(2L, viewModel.state.completionToken)
        viewModel.delete()
        assertEquals(2L, viewModel.state.completionToken)
    }

    @Test
    fun invalidTitleSaveDoesNotComplete() {
        val viewModel = TaskEditorViewModel(context)
        viewModel.load(taskId = null)
        viewModel.update { it.copy(title = "   ") }

        viewModel.save()

        assertEquals(0L, viewModel.state.completionToken)
        assertEquals(EditorError.TITLE_REQUIRED, viewModel.state.error)
    }

    @Test
    fun explicitBackDiscardsDraftSoReopenReloads() {
        val viewModel = TaskEditorViewModel(context)
        viewModel.load(taskId = null)
        viewModel.update { it.copy(title = "Draft") }

        viewModel.discardDraft()
        viewModel.load(taskId = null)

        assertEquals("", viewModel.state.title)
    }

    @Test
    fun successfulSaveCompletesOnce() {
        val viewModel = TaskEditorViewModel(context)
        viewModel.load(taskId = null)
        viewModel.update { it.copy(title = "Pill") }

        viewModel.save()
        awaitState(viewModel) { viewModel.state.completionToken >= 1L }
        assertEquals(1L, viewModel.state.completionToken)

        viewModel.save()
        assertEquals(1L, viewModel.state.completionToken)
    }

    @Test
    fun deleteDuringAsyncReloadDoesNotTargetThePreviousTask() {
        val db = AppDatabase.get(context)
        val viewModel = TaskEditorViewModel(context)

        val taskA = runBlocking { db.taskDao().upsert(recurringTask(title = "Task A")) }
        viewModel.load(taskA)
        awaitState(viewModel) { viewModel.state.loaded && viewModel.state.title == "Task A" }

        val taskB = runBlocking { db.taskDao().upsert(recurringTask(title = "Task B")) }
        viewModel.load(taskB)

        viewModel.delete()
        // The reload is still suspended in its Room call, so a correct delete has no task to
        // target and completes synchronously. A delete that read the previous task would instead
        // launch an async archive and leave the token at 0 here.
        assertEquals(1L, viewModel.state.completionToken)

        awaitState(viewModel) { viewModel.state.loaded }

        val a = runBlocking { db.taskDao().getById(taskA) }
        val b = runBlocking { db.taskDao().getById(taskB) }
        assertNotNull(a)
        assertFalse("Previous task must not be archived by a delete during reload", a!!.archived)
        assertNotNull(b)
        assertFalse(b!!.archived)
    }

    @Test
    fun completedTokenSurvivesAnInFlightReload() {
        val db = AppDatabase.get(context)
        val viewModel = TaskEditorViewModel(context)

        val taskA = runBlocking { db.taskDao().upsert(recurringTask(title = "Task A")) }
        viewModel.load(taskA)
        awaitState(viewModel) { viewModel.state.loaded && viewModel.state.title == "Task A" }

        val taskB = runBlocking { db.taskDao().upsert(recurringTask(title = "Task B")) }
        viewModel.load(taskB)
        viewModel.delete()
        assertEquals(1L, viewModel.state.completionToken)

        awaitState(viewModel) { viewModel.state.loaded }
        assertEquals(1L, viewModel.state.completionToken)
    }

    private fun awaitState(
        viewModel: TaskEditorViewModel,
        timeoutMillis: Long = 5_000,
        predicate: () -> Boolean,
    ) {
        runBlocking {
            withTimeout(timeoutMillis) {
                while (!predicate()) {
                    shadowOf(Looper.getMainLooper()).idle()
                    delay(10)
                }
            }
        }
    }
}
