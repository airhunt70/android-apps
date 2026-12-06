package com.kimi.englishlessonapp.reader

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.data.local.overlay.LessonStatus
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LessonProgressRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repository: LessonProgressRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        repository = LessonProgressRepository(db.overlayDao())
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun viewingALessonMarksItInProgress() = runTest {
        repository.markViewed("core", "lsn1", Instant.parse("2026-09-14T09:00:00Z"))

        val progress = repository.mostRecentInProgress()
        assertEquals(LessonStatus.IN_PROGRESS, progress?.status)
        assertEquals("lsn1", progress?.lessonKey)
    }

    @Test
    fun markingDoneRemovesItFromTheContinueQueue() = runTest {
        repository.markViewed("core", "lsn1", Instant.parse("2026-09-14T09:00:00Z"))
        repository.markDone("core", "lsn2", Instant.parse("2026-09-14T10:00:00Z"))

        // lsn2 is DONE, so the in-progress flow still points at lsn1.
        assertEquals("lsn1", repository.observeInProgress().first()?.lessonKey)
        assertEquals(
            LessonStatus.DONE,
            db.overlayDao().getProgress("core", "lsn2")?.status,
        )
    }

    @Test
    fun viewingADoneLessonNeverDowngradesIt() = runTest {
        repository.markDone("core", "lsn1", Instant.parse("2026-09-14T09:00:00Z"))
        repository.markViewed("core", "lsn1", Instant.parse("2026-09-14T11:00:00Z"))

        assertEquals(LessonStatus.DONE, db.overlayDao().getProgress("core", "lsn1")?.status)
        assertNull(repository.mostRecentInProgress())
    }

    @Test
    fun noProgressMeansNoContinueCard() = runTest {
        assertNull(repository.observeInProgress().first())
    }

    @Test
    fun completedKeysListEveryDoneLesson() = runTest {
        repository.markViewed("core", "lsn1", Instant.parse("2026-09-14T09:00:00Z"))
        repository.markDone("core", "lsn2", Instant.parse("2026-09-14T10:00:00Z"))
        repository.markDone("a2b1", "lsn38", Instant.parse("2026-09-14T11:00:00Z"))

        assertEquals(setOf("core/lsn2", "a2b1/lsn38"), repository.observeCompletedKeys().first())
    }
}
