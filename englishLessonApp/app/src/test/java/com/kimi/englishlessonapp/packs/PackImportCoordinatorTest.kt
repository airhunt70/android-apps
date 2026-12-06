package com.kimi.englishlessonapp.packs

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.backup.SafSizeCapException
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.srs.CardState
import com.kimi.englishlessonapp.srs.LearningState
import com.kimi.englishlessonapp.support.PackBuilder
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PackImportCoordinatorTest {
    private lateinit var db: AppDatabase
    private lateinit var coordinator: PackImportCoordinator
    private val fixedNow = Instant.parse("2026-09-14T00:00:00Z")

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        coordinator = PackImportCoordinator(PackInstaller(db, clock = { fixedNow }))
    }

    @After
    fun tearDown() {
        db.close()
    }

    private class FakeSource(
        override val fileName: String?,
        private val bytes: ByteArray,
    ) : PackImportSource {
        override suspend fun read(): ByteArray = bytes
    }

    private class SizeCappedSource(override val fileName: String?) : PackImportSource {
        override suspend fun read(): ByteArray =
            throw SafSizeCapException(PlpackValidator.DEFAULT_MAX_BYTES)
    }

    private fun pack(
        version: String,
        packId: String = "addon",
        minAppSchemaVersion: Int = 1,
        vararg keys: String,
    ): ByteArray {
        val builder = PackBuilder(
            packId = packId,
            packVersion = version,
            minAppSchemaVersion = minAppSchemaVersion,
        )
        keys.forEachIndexed { index, key -> builder.lesson(key, index + 1) }
        return builder.build()
    }

    @Test
    fun installsAFreshPack() = runTest {
        val result = coordinator.import(FakeSource("addon.plpack", pack("1.0.0", keys = arrayOf("lsn1"))))

        val installed = result as PackImportResult.Installed
        assertEquals(InstallAction.FRESH, installed.action)
        assertEquals("addon", installed.packId)
        assertEquals("1.0.0", installed.version)
        assertEquals(1, installed.lessonCount)
        assertTrue(db.contentDao().getCards("addon").isNotEmpty())
    }

    @Test
    fun sameVersionIsAnIdempotentReimport() = runTest {
        coordinator.import(FakeSource("addon.plpack", pack("1.0.0", keys = arrayOf("lsn1"))))

        val result = coordinator.import(FakeSource("addon.plpack", pack("1.0.0", keys = arrayOf("lsn1"))))

        assertEquals(InstallAction.REIMPORTED, (result as PackImportResult.Installed).action)
        assertEquals("1.0.0", db.contentDao().getPack("addon")!!.packVersion)
    }

    @Test
    fun higherVersionMergesAndKeepsOverlays() = runTest {
        coordinator.import(FakeSource("addon.plpack", pack("1.0.0", keys = arrayOf("lsn1"))))
        val cardKey = db.contentDao().getCardKeys("addon").first()
        db.overlayDao().upsertCardState(
            CardState(cardKey = cardKey, state = LearningState.REVIEW, due = fixedNow, intervalDays = 8.0),
        )

        val result = coordinator.import(FakeSource("addon.plpack", pack("2.0.0", keys = arrayOf("lsn1"))))

        assertEquals(InstallAction.UPGRADED, (result as PackImportResult.Installed).action)
        val state = db.overlayDao().getCardState(cardKey)
        assertEquals(LearningState.REVIEW, state!!.state)
        assertEquals(8.0, state.intervalDays, 1e-9)
        assertFalse(state.orphaned)
    }

    @Test
    fun downgradeIsRejectedAndContentIsKept() = runTest {
        coordinator.import(FakeSource("addon.plpack", pack("2.0.0", keys = arrayOf("lsn1"))))

        val result = coordinator.import(FakeSource("addon.plpack", pack("1.0.0", keys = arrayOf("lsn1"))))

        assertEquals(PackFailureCode.DOWNGRADE, (result as PackImportResult.Rejected).code)
        assertEquals("2.0.0", db.contentDao().getPack("addon")!!.packVersion)
    }

    @Test
    fun newerMinAppSchemaIsRejected() = runTest {
        val result = coordinator.import(
            FakeSource("addon.plpack", pack("1.0.0", minAppSchemaVersion = 2, keys = arrayOf("lsn1"))),
        )

        assertEquals(PackFailureCode.NEEDS_NEWER_APP, (result as PackImportResult.Rejected).code)
    }

    @Test
    fun unsafeZipEntryIsRejected() = runTest {
        val bytes = PackBuilder(packId = "addon", packVersion = "1.0.0")
            .lesson("lsn1", 1)
            .extra("../evil.json", "{}".toByteArray())
            .build()

        val result = coordinator.import(FakeSource("addon.plpack", bytes))

        assertEquals(PackFailureCode.UNSAFE_ENTRY, (result as PackImportResult.Rejected).code)
        assertFalse(db.contentDao().getPacks().any { it.packId == "addon" })
    }

    @Test
    fun wrongExtensionIsRejectedWithoutReading() = runTest {
        val result = coordinator.import(FakeSource("notes.txt", byteArrayOf(0x50, 0x4B, 0x03, 0x04)))

        assertEquals(PackFailureCode.WRONG_FILE_TYPE, (result as PackImportResult.Rejected).code)
    }

    @Test
    fun nonZipBytesWithPlpackNameAreRejected() = runTest {
        val result = coordinator.import(FakeSource("addon.plpack", byteArrayOf(1, 2, 3, 4)))

        assertEquals(PackFailureCode.NOT_A_ZIP, (result as PackImportResult.Rejected).code)
    }

    @Test
    fun aFileOverTheSizeCapIsRejectedWithSizeCap() = runTest {
        val result = coordinator.import(SizeCappedSource("addon.plpack"))

        assertEquals(PackFailureCode.SIZE_CAP, (result as PackImportResult.Rejected).code)
    }

    @Test
    fun aNullFileNameBypassesOnlyTheExtensionCheck() = runTest {
        val invalid = coordinator.import(FakeSource(null, byteArrayOf(1, 2, 3, 4)))

        assertEquals(PackFailureCode.NOT_A_ZIP, (invalid as PackImportResult.Rejected).code)

        val valid = coordinator.import(FakeSource(null, pack("1.0.0", keys = arrayOf("lsn1"))))

        assertEquals(InstallAction.FRESH, (valid as PackImportResult.Installed).action)
    }

    @Test
    fun reservedCorePackIdIsRejected() = runTest {
        val result = coordinator.import(FakeSource("addon.plpack", pack("1.0.0", packId = "core", keys = arrayOf("lsn1"))))

        assertEquals(PackFailureCode.RESERVED_PACK_ID, (result as PackImportResult.Rejected).code)
    }
}
