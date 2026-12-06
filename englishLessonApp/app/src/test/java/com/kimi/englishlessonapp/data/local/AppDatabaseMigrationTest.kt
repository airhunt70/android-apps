package com.kimi.englishlessonapp.data.local

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migration-test harness (SPEC "Room": explicit migrations, exported schemas, migration test).
 *
 * Phase 3 needs **no schema change** — `LessonNote.updatedAt`, `LessonProgress.completedAt` /
 * `lastViewedAt` and `CardState.lastReviewedAt` already exist — so the DB stays at **version 1** and
 * there is no `Migration(1, 2)` yet.
 *
 * These tests still pin the harness: they build a database from the **checked-in** `1.json` schema
 * and then open it with the current entity definitions, which Room accepts only when the exported
 * schema's identity hash matches the entities. The first migration-specific data test lands with v2.
 */
@RunWith(AndroidJUnit4::class)
class AppDatabaseMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "englishlessonapp-migration-test.db"
    private val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    @Test
    fun checkedInV1SchemaOpensWithTheCurrentEntities() {
        context.deleteDatabase(dbName)
        try {
            helper.createDatabase(dbName, 1).close()

            val db = Room.databaseBuilder(context, AppDatabase::class.java, dbName).build()
            try {
                // Touching the writable database makes Room verify the room_master_table identity
                // hash written from the checked-in schema against the compiled entities.
                db.openHelper.writableDatabase
                assertEquals(1, db.openHelper.readableDatabase.version)
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun currentEntitiesValidateAgainstTheExportedV1Schema() {
        context.deleteDatabase(dbName)
        try {
            helper.createDatabase(dbName, 1).close()
            helper.runMigrationsAndValidate(dbName, 1, true).close()
        } finally {
            context.deleteDatabase(dbName)
        }
    }
}
