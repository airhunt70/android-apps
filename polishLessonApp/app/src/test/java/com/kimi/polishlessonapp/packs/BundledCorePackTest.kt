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
 * Verifies the checked-in `assets/packs/core.plpack` fixture against the real validator, installs
 * it through the repository initializer, and confirms both lessons parse back from
 * `LessonBodyEntity` (SPEC `.plpack` + Phase 1 reader path).
 */
@RunWith(AndroidJUnit4::class)
class BundledCorePackTest {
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

    private fun assetBytes(): ByteArray =
        context.assets.open("packs/core.plpack").use { it.readBytes() }

    @Test
    fun bundledCorePackValidatesWithCorrectChecksumsAndPinnedBlocks() {
        val pack = PlpackValidator().validate(assetBytes(), isBundled = true)

        assertEquals("core", pack.manifest.packId)
        assertEquals(SemVer(1, 0, 0), pack.manifest.packVersion)
        assertEquals(2, pack.lessons.size)
        assertEquals(2, pack.manifest.lessonCount)
        assertTrue(pack.aggregateSha256.isNotBlank())

        val byKey = pack.lessons.associateBy { it.manifestLesson.lessonKey }
        assertEquals(setOf("lsn1", "lsn2"), byKey.keys)
        assertEquals(3, byKey.getValue("lsn1").lesson.block)
        assertEquals(4, byKey.getValue("lsn2").lesson.block)
        assertEquals("A1+", byKey.getValue("lsn1").lesson.level.token)
        assertEquals("A2", byKey.getValue("lsn2").lesson.level.token)
    }

    @Test
    fun bundledCorePackInstallsAndReaderParsesBothLessons() = runTest {
        val initializer = RepositoryInitializer(
            readBundled = { assetBytes() },
            installer = PackInstaller(db),
            contentDao = db.contentDao(),
        )

        val outcome = initializer.ensureCorePack()
        assertTrue(outcome is InstallOutcome.Installed)

        val repository = LessonReaderRepository(db.contentDao())
        for (key in listOf("lsn1", "lsn2")) {
            val body = db.contentDao().getBody("core", key)
            assertNotNull(body)
            val lesson = repository.loadLesson("core", key)
            assertNotNull(lesson)
            assertEquals(key, lesson!!.lessonKey)
            assertTrue(lesson.story.sentences.isNotEmpty())
            assertTrue(lesson.grammar.examples.isNotEmpty())
            assertTrue(lesson.practice.isNotEmpty())
        }
        assertTrue(db.contentDao().getCards("core").isNotEmpty())
    }
}
