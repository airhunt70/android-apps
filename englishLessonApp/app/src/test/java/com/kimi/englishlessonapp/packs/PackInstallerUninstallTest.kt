package com.kimi.englishlessonapp.packs

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.data.local.overlay.LessonNote
import com.kimi.englishlessonapp.data.local.overlay.LessonProgress
import com.kimi.englishlessonapp.data.local.overlay.LessonStatus
import com.kimi.englishlessonapp.srs.CardState
import com.kimi.englishlessonapp.srs.Grade
import com.kimi.englishlessonapp.srs.LearningState
import com.kimi.englishlessonapp.srs.ReviewLog
import com.kimi.englishlessonapp.support.PackBuilder
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PackInstallerUninstallTest {
    private lateinit var db: AppDatabase
    private lateinit var installer: PackInstaller
    private val fixedNow = Instant.parse("2026-09-14T00:00:00Z")

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        installer = PackInstaller(db, clock = { fixedNow })
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun installCore() = installer.install(
        PackBuilder(packVersion = "1.0.0").lesson("lsn1", 1).build(),
        isBundled = true,
    )

    private suspend fun seedOverlays(): String {
        val cardKey = db.contentDao().getCardKeys("core").first()
        db.overlayDao().upsertCardState(
            CardState(cardKey = cardKey, state = LearningState.REVIEW, due = fixedNow, intervalDays = 8.0),
        )
        db.overlayDao().insertReviewLog(
            ReviewLog(
                id = 0,
                cardKey = cardKey,
                grade = Grade.GOOD,
                reviewedAt = fixedNow,
                priorIntervalDays = 0.0,
                nextIntervalDays = 8.0,
                ease = 2.5,
                elapsedDays = 0,
                scheduledDays = 8,
                stability = null,
                difficulty = null,
                isNewCard = false,
            ),
        )
        db.overlayDao().upsertProgress(
            LessonProgress("core", "lsn1", LessonStatus.IN_PROGRESS, null, fixedNow),
        )
        db.overlayDao().upsertNote(LessonNote("core", "lsn1", "note", updatedAt = fixedNow))
        return cardKey
    }

    @Test
    fun uninstallKeepProgressOrphansAndSuspendsCardState() = runTest {
        installCore()
        val cardKey = seedOverlays()

        val existed = installer.uninstall("core", deleteProgress = false)

        assertTrue(existed)
        assertTrue(db.contentDao().getPacks().isEmpty())
        assertTrue(db.contentDao().getCards("core").isEmpty())
        assertTrue(db.contentDao().getBody("core", "lsn1") == null)

        val orphan = db.overlayDao().getCardState(cardKey)
        assertNotNull(orphan)
        assertTrue(orphan!!.orphaned)
        assertEquals(LearningState.SUSPENDED, orphan.state)
        assertEquals(LearningState.REVIEW, orphan.priorState)
        assertEquals(8.0, orphan.intervalDays, 1e-9)
        assertNotNull(db.overlayDao().getProgress("core", "lsn1"))
        assertNotNull(db.overlayDao().getNote("core", "lsn1"))
        assertTrue(db.overlayDao().getReviewLogs(cardKey).isNotEmpty())
    }

    @Test
    fun uninstallDeleteProgressRemovesOverlaysForThePack() = runTest {
        installCore()
        val cardKey = seedOverlays()

        installer.uninstall("core", deleteProgress = true)

        assertNull(db.overlayDao().getCardState(cardKey))
        assertNull(db.overlayDao().getProgress("core", "lsn1"))
        assertNull(db.overlayDao().getNote("core", "lsn1"))
        assertTrue(db.overlayDao().getReviewLogs(cardKey).isEmpty())
        assertTrue(db.overlayDao().getAllReviewLogs().isEmpty())
    }

    @Test
    fun uninstallKeepProgressRetainsReviewLogsForThePack() = runTest {
        installCore()
        val cardKey = seedOverlays()

        installer.uninstall("core", deleteProgress = false)

        assertTrue(db.overlayDao().getReviewLogs(cardKey).isNotEmpty())
    }

    @Test
    fun reinstallAfterKeepProgressReattachesTheSchedule() = runTest {
        installCore()
        val cardKey = seedOverlays()
        installer.uninstall("core", deleteProgress = false)

        installCore()

        val restored = db.overlayDao().getCardState(cardKey)
        assertNotNull(restored)
        assertFalse(restored!!.orphaned)
        assertEquals(LearningState.REVIEW, restored.state)
        assertNull(restored.priorState)
        assertEquals(8.0, restored.intervalDays, 1e-9)
    }

    @Test
    fun uninstallDeleteProgressRemovesOrphansLeftByAPriorReimport() = runTest {
        installCore()
        val orphanKey = seedOverlays()
        // Re-import a pack that no longer contains lsn1: its cards are gone, so its overlay rows are
        // orphaned and are no longer returned by `getCardKeys`.
        installer.install(PackBuilder(packVersion = "1.1.0").lesson("lsn2", 2).build(), isBundled = true)
        assertTrue(db.overlayDao().getCardState(orphanKey)!!.orphaned)

        installer.uninstall("core", deleteProgress = true)

        assertNull(db.overlayDao().getCardState(orphanKey))
        assertTrue(db.overlayDao().getReviewLogs(orphanKey).isEmpty())
    }

    @Test
    fun uninstallingAnUnknownPackReturnsFalse() = runTest {
        assertFalse(installer.uninstall("missing"))
    }
}
