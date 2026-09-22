package com.kimi.polishlessonapp.initializer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.polishlessonapp.data.local.AppDatabase
import com.kimi.polishlessonapp.packs.InstallOutcome
import com.kimi.polishlessonapp.packs.PackInstaller
import com.kimi.polishlessonapp.support.LessonFixture
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RepositoryInitializerTest {
    private lateinit var db: AppDatabase
    private lateinit var installer: PackInstaller

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        installer = PackInstaller(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun initializer(version: String): RepositoryInitializer =
        RepositoryInitializer(
            readBundled = { coreZip(version) },
            installer = installer,
            contentDao = db.contentDao(),
        )

    @Test
    fun installsCorePackWhenAbsent() = runTest {
        val outcome = initializer("1.0.0").ensureCorePack()

        assertTrue(outcome is InstallOutcome.Installed)
        assertNotNull(db.contentDao().getPack("core"))
        assertEquals("1.0.0", db.contentDao().getPack("core")!!.packVersion)
        assertTrue(db.contentDao().getPack("core")!!.isBundled)
    }

    @Test
    fun skipsWhenTheBundledVersionIsNotHigher() = runTest {
        initializer("1.0.0").ensureCorePack()

        val outcome = initializer("1.0.0").ensureCorePack()

        assertNull(outcome)
    }

    @Test
    fun installsWhenTheBundledVersionIsHigher() = runTest {
        initializer("1.0.0").ensureCorePack()

        val outcome = initializer("2.0.0").ensureCorePack()

        assertTrue(outcome is InstallOutcome.Installed)
        assertEquals("2.0.0", db.contentDao().getPack("core")!!.packVersion)
    }

    @Test
    fun installsEveryBundledPackOnceAndSkipsTheCurrent() = runTest {
        val paths = RepositoryInitializer.BUNDLED_ASSET_PATHS
        val initializer = RepositoryInitializer(
            readBundled = { path ->
                if (path == RepositoryInitializer.ADDON_ASSET_PATH) {
                    packZip("a2b1", "1.0.0", "lsn38", 38)
                } else {
                    coreZip("1.0.0")
                }
            },
            installer = installer,
            contentDao = db.contentDao(),
        )

        assertEquals(2, initializer.ensureBundledPacks(paths).size)
        assertTrue(db.contentDao().getPack("core")!!.isBundled)
        assertTrue(db.contentDao().getPack("a2b1")!!.isBundled)

        assertTrue(initializer.ensureBundledPacks(paths).isEmpty())
    }

    /** Builds a real core-pack zip using the same manifest rules the validator enforces. */
    private fun coreZip(version: String): ByteArray = packZip("core", version, "lsn1", 1)

    private fun packZip(packId: String, version: String, key: String, number: Int): ByteArray {
        val lessonBytes = LessonFixture.json(key, number).toByteArray(Charsets.UTF_8)
        val sha = com.kimi.polishlessonapp.packs.Hashing.sha256Hex(lessonBytes)
        val manifest = """
            {
              "schemaVersion": 1,
              "minAppSchemaVersion": 1,
              "packId": "$packId",
              "packVersion": "$version",
              "title": "$packId",
              "createdAt": "2026-09-14T00:00:00Z",
              "lessonCount": 1,
              "lessons": [
                { "lessonKey": "$key", "number": $number, "file": "lessons/$key.json", "sha256": "$sha" }
              ]
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(manifest)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("lessons/$key.json"))
            zip.write(lessonBytes)
            zip.closeEntry()
        }
        return output.toByteArray()
    }
}
