package com.kimi.polishlessonapp.packs

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.polishlessonapp.data.local.AppDatabase
import com.kimi.polishlessonapp.initializer.RepositoryInitializer
import com.kimi.polishlessonapp.reader.LessonReaderRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the checked-in `assets/packs/a2b1.plpack` add-on: it is a separate `a2b1` pack (never
 * `core`), it installs alongside the bundled core pack through [RepositoryInitializer], and the
 * ladder parses end to end.
 */
@RunWith(AndroidJUnit4::class)
class BundledAddonPackTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun assetBytes(path: String): ByteArray =
        context.assets.open(path).use { it.readBytes() }

    @Test
    fun bundledAddonPackIsA2b1AndNotCore() {
        val pack = PlpackValidator().validate(
            assetBytes(RepositoryInitializer.ADDON_ASSET_PATH),
            isBundled = true,
        )

        assertEquals("a2b1", pack.manifest.packId)
        assertEquals(SemVer(1, 0, 0), pack.manifest.packVersion)
        assertEquals(63, pack.lessons.size)
        assertEquals(63, pack.manifest.lessonCount)

        val byKey = pack.lessons.associateBy { it.manifestLesson.lessonKey }
        assertEquals((38..100).map { "lsn$it" }.toSet(), byKey.keys)
        assertEquals(4, byKey.getValue("lsn38").lesson.block)
        assertEquals("A2", byKey.getValue("lsn38").lesson.level.token)
        assertEquals(7, byKey.getValue("lsn76").lesson.block)
        assertEquals("B1", byKey.getValue("lsn76").lesson.level.token)
    }

    @Test
    fun bundledPacksInstallTogetherAndAddonLessonsParse() = runTest {
        val initializer = RepositoryInitializer.fromAssets(
            assetManager = context.assets,
            installer = PackInstaller(db),
            contentDao = db.contentDao(),
        )

        val outcomes = initializer.ensureBundledPacks()
        assertEquals(2, outcomes.size)
        assertTrue(outcomes.all { it is InstallOutcome.Installed })

        assertTrue(db.contentDao().getPack("core")!!.isBundled)
        assertTrue(db.contentDao().getPack("a2b1")!!.isBundled)

        val repository = LessonReaderRepository(db.contentDao())
        for (key in listOf("lsn38", "lsn76", "lsn100")) {
            val lesson = repository.loadLesson("a2b1", key)
            assertNotNull(lesson)
            assertEquals(key, lesson!!.lessonKey)
            assertTrue(lesson.practice.isNotEmpty())
        }

        // A second run finds every bundled pack already current.
        assertTrue(initializer.ensureBundledPacks().isEmpty())
    }
}
