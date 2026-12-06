package com.kimi.englishlessonapp.packs

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.srs.CardState
import com.kimi.englishlessonapp.srs.LearningState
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
class PackInstallerTest {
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

    private fun pack(version: String, vararg keys: String): ByteArray {
        val builder = PackBuilder(packVersion = version)
        keys.forEachIndexed { index, key -> builder.lesson(key, index + 1) }
        return builder.build()
    }

    @Test
    fun installsBundledPackWritesBodyThenDerivesCards() = runTest {
        val outcome = installer.install(pack("1.0.0", "lsn1"), isBundled = true)

        assertTrue(outcome is InstallOutcome.Installed)
        val contentDao = db.contentDao()
        assertEquals("core", contentDao.getPacks().single().packId)
        assertNotNull(contentDao.getBody("core", "lsn1"))
        assertTrue(contentDao.getCards("core").isNotEmpty())
        assertTrue(contentDao.getGlosses("core", "lsn1").isNotEmpty())
        assertTrue(contentDao.getCards("core").all { it.cardKey.startsWith("core/lsn1/") })
    }

    @Test
    fun reimportIsIdempotentAndPreservesOverlayState() = runTest {
        installer.install(pack("1.0.0", "lsn1"), isBundled = true)
        val cardKey = db.contentDao().getCardKeys("core").first()
        db.overlayDao().upsertCardState(
            CardState(
                cardKey = cardKey,
                state = LearningState.REVIEW,
                due = fixedNow,
                intervalDays = 9.0,
                ease = 2.10,
                reps = 4,
            ),
        )

        installer.install(pack("1.0.0", "lsn1"), isBundled = true)

        val state = db.overlayDao().getCardState(cardKey)
        assertNotNull(state)
        assertEquals(LearningState.REVIEW, state!!.state)
        assertEquals(9.0, state.intervalDays, 1e-9)
        assertEquals(2.10, state.ease, 1e-9)
        assertFalse(state.orphaned)
        assertTrue(db.contentDao().getCards("core").isNotEmpty())
    }

    @Test
    fun removedLessonOrphansAndSuspendsItsCardState() = runTest {
        installer.install(pack("1.0.0", "lsn1", "lsn2"), isBundled = true)
        val lsn2Key = db.contentDao().getCardsForLesson("core", "lsn2").first().cardKey
        db.overlayDao().upsertCardState(
            CardState(
                cardKey = lsn2Key,
                state = LearningState.REVIEW,
                due = fixedNow,
                intervalDays = 8.0,
                ease = 2.20,
                reps = 3,
            ),
        )

        installer.install(pack("2.0.0", "lsn1"), isBundled = true)

        assertTrue(db.contentDao().getCardsForLesson("core", "lsn2").isEmpty())
        val orphan = db.overlayDao().getCardState(lsn2Key)
        assertNotNull(orphan)
        assertTrue(orphan!!.orphaned)
        assertEquals(LearningState.SUSPENDED, orphan.state)
        assertEquals(LearningState.REVIEW, orphan.priorState)
        assertEquals(8.0, orphan.intervalDays, 1e-9)
        assertEquals(2.20, orphan.ease, 1e-9)
    }

    @Test
    fun returningLessonUnorphansAndRestoresStateFromPriorState() = runTest {
        installer.install(pack("1.0.0", "lsn1", "lsn2"), isBundled = true)
        val lsn2Key = db.contentDao().getCardsForLesson("core", "lsn2").first().cardKey
        db.overlayDao().upsertCardState(
            CardState(
                cardKey = lsn2Key,
                state = LearningState.REVIEW,
                due = fixedNow,
                intervalDays = 8.0,
                ease = 2.20,
            ),
        )
        installer.install(pack("2.0.0", "lsn1"), isBundled = true)
        installer.install(pack("3.0.0", "lsn1", "lsn2"), isBundled = true)

        val restored = db.overlayDao().getCardState(lsn2Key)
        assertNotNull(restored)
        assertFalse(restored!!.orphaned)
        assertEquals(LearningState.REVIEW, restored.state)
        assertNull(restored.priorState)
        assertEquals(8.0, restored.intervalDays, 1e-9)
    }

    @Test
    fun lowerVersionIsRefusedAndContentIsKept() = runTest {
        installer.install(pack("2.0.0", "lsn1"), isBundled = true)

        val outcome = installer.install(pack("1.0.0", "lsn1"), isBundled = true)

        assertTrue(outcome is InstallOutcome.Refused)
        assertEquals("2.0.0", db.contentDao().getPack("core")!!.packVersion)
    }

    @Test
    fun theBundledCorePackIsPersistedAsBundledRegardlessOfTheInstallFlag() = runTest {
        val validated = PlpackValidator().validate(pack("1.0.0", "lsn1"), isBundled = true)
            .copy(isBundled = false)

        installer.installValidated(validated)

        assertTrue(db.contentDao().getPack("core")!!.isBundled)
    }

    @Test(expected = PackValidationException::class)
    fun malformedZipIsRejectedWithoutWriting() = runTest {
        try {
            installer.install(byteArrayOf(1, 2, 3, 4), isBundled = true)
        } finally {
            assertNull(db.contentDao().getPack("core"))
        }
    }

    @Test(expected = PackValidationException::class)
    fun duplicateCardsAreRejectedAtInstall() = runTest {
        val json = com.kimi.englishlessonapp.support.LessonFixture.json("lsn1", 1)
            .replace("Alfa jest tutaj.", "Alfa i beta.")
            .replace("Beta jest tam.", "Alfa i beta.")
        installer.install(PackBuilder().lesson("lsn1", 1, json).build(), isBundled = true)
    }
}
