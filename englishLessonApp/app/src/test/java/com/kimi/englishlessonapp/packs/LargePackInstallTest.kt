package com.kimi.englishlessonapp.packs

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.support.PackBuilder
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression: a pack whose derived card set exceeds SQLite's bind-variable limit (999 on older
 * Android, e.g. the A70) must still install and uninstall. The `cardKey IN (…)` overlay queries are
 * chunked by [PackInstaller], otherwise Room emits one `?` per key and SQLite fails with
 * `too many SQL variables`.
 */
@RunWith(AndroidJUnit4::class)
class LargePackInstallTest {
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun aPackWithMoreThanTheSqliteVariableLimitInstallsAndUninstalls() = runTest {
        val builder = PackBuilder(packId = "big", packVersion = "1.0.0")
        repeat(60) { index -> builder.lesson("lsn${index + 1}", index + 1) }
        val installer = PackInstaller(db)

        val outcome = installer.install(builder.build(), isBundled = false)
        assertTrue(outcome is InstallOutcome.Installed)

        val cardCount = db.contentDao().getCards("big").size
        assertTrue("expected >999 cards, got $cardCount", cardCount > 999)

        // keep-progress uninstall reads and rewrites the same oversized card-key set.
        assertTrue(installer.uninstall("big", deleteProgress = false))
    }
}
