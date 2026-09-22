package com.kimi.reminderapp.data.local

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kimi.reminderapp.domain.ReminderSchedule
import com.kimi.reminderapp.migration1To2
import com.kimi.reminderapp.migration2To3
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Room only ships the v3 schema, so [androidx.room.testing.MigrationTestHelper] cannot build a v2
 * database to migrate from. Instead this builds a v2-shaped database with raw SQL, runs the real
 * `AppDatabase.MIGRATION_2_3` against it, and checks the resulting data.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class AppDatabaseMigration2To3Test {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "migration-2-3-test.db"
    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val insertedDueAt = mutableMapOf<Long, Long?>()
    private lateinit var db: SupportSQLiteDatabase
    private lateinit var originalDefault: TimeZone

    @Before
    fun setUp() {
        originalDefault = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
        context.deleteDatabase(dbName)
        insertedDueAt.clear()
        db = newV2Database()
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(dbName)
        TimeZone.setDefault(originalDefault)
    }

    @Test
    fun recurringRowsBackfillScheduledTimeAndClearDueAt() {
        insertTask(id = 1, recurring = true, dueAt = millis(2026, 9, 12, 9, 30))
        insertTask(id = 2, recurring = true, dueAt = millis(2026, 9, 12, 21, 15))

        migration2To3().migrate(db)

        val rows = recurringRows()
        assertEquals(2, rows.size)
        rows.forEach { row ->
            assertEquals(
                ReminderSchedule.localTimeOf(insertedDueAt.getValue(row.id)!!, zone).toString(),
                row.scheduledTime,
            )
            assertNull(row.dueAtAfter)
        }
        assertEquals(LocalTime.of(9, 30).toString(), rows.single { it.id == 1L }.scheduledTime)
        assertEquals(LocalTime.of(21, 15).toString(), rows.single { it.id == 2L }.scheduledTime)
    }

    @Test
    fun oneShotRowsKeepDueAtAndGetNoScheduledTime() {
        val due = millis(2026, 9, 12, 14, 0)
        insertTask(id = 1, recurring = false, dueAt = due)
        insertTask(id = 2, recurring = false, dueAt = null)

        migration2To3().migrate(db)

        val rows = oneShotRows()
        assertEquals(2, rows.size)
        assertEquals(due, rows.single { it.id == 1L }.dueAtAfter)
        assertNull(rows.single { it.id == 1L }.scheduledTime)
        assertNull(rows.single { it.id == 2L }.dueAtAfter)
        assertNull(rows.single { it.id == 2L }.scheduledTime)
    }

    @Test
    fun materializingBeforeUpdatingMigratesEveryRecurringRow() {
        // Mutating `tasks` while a cursor over it is still open can skip rows; several rows prove
        // the migration materializes first and never loses one.
        val dues = listOf(
            millis(2026, 9, 12, 6, 0),
            millis(2026, 9, 12, 7, 0),
            millis(2026, 9, 12, 8, 0),
            millis(2026, 9, 12, 9, 0),
            millis(2026, 9, 12, 10, 0),
        )
        dues.forEachIndexed { index, due ->
            insertTask(id = (index + 1).toLong(), recurring = true, dueAt = due)
        }

        migration2To3().migrate(db)

        val rows = recurringRows()
        assertEquals(dues.size, rows.size)
        dues.forEachIndexed { index, due ->
            val row = rows.single { it.id == (index + 1).toLong() }
            assertEquals(ReminderSchedule.localTimeOf(due, zone).toString(), row.scheduledTime)
            assertNull(row.dueAtAfter)
        }
    }

    @Test
    fun migrationAddsScheduledTimeColumnAndLeavesOccurrencesUntouched() {
        insertTask(id = 1, recurring = true, dueAt = millis(2026, 9, 12, 9, 0))
        db.execSQL(
            "INSERT INTO occurrences (id, taskId, occurrenceDate, scheduledAt, status, completedAt, " +
                "snoozedUntil, lastNotifiedAt, repeatCount, createdAt) " +
                "VALUES (1, 1, '2026-09-12', ?, 'PENDING', NULL, NULL, NULL, 0, 0)",
            arrayOf<Any?>(millis(2026, 9, 12, 9, 0)),
        )

        migration2To3().migrate(db)

        assertTrue(columnNames("tasks").contains("scheduledTime"))
        assertEquals(1, countRows("occurrences"))
        assertEquals("PENDING", queryString("SELECT status FROM occurrences WHERE id = 1"))
    }

    @Test
    fun migrationProducesASchemaThatRoomValidates() {
        val name = "migration-validation.db"
        context.deleteDatabase(name)
        try {
            val raw = newV2Database(name)
            insertTask(id = 1, recurring = true, dueAt = millis(2026, 9, 12, 9, 0), on = raw)
            insertTask(id = 2, recurring = false, dueAt = millis(2026, 9, 12, 10, 0), on = raw)
            raw.close()

            val helper = MigrationTestHelper(
                InstrumentationRegistry.getInstrumentation(),
                AppDatabase::class.java,
            )
            helper.runMigrationsAndValidate(name, 3, true, migration2To3()).close()
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun chainedV1ToV2ToV3MigratesRecurringRowsAndValidates() {
        val name = "migration-chain-test.db"
        context.deleteDatabase(name)
        try {
            val raw = newV1Database(name)
            insertTask(id = 1, recurring = true, dueAt = millis(2026, 9, 12, 9, 30), on = raw)
            insertTask(id = 2, recurring = false, dueAt = millis(2026, 9, 12, 10, 0), on = raw)
            raw.close()

            val helper = MigrationTestHelper(
                InstrumentationRegistry.getInstrumentation(),
                AppDatabase::class.java,
            )
            val migrated = helper.runMigrationsAndValidate(
                name,
                3,
                true,
                migration1To2(),
                migration2To3(),
            )
            val scheduled = migrated.query("SELECT scheduledTime FROM tasks WHERE id = 1")
                .use { cursor ->
                    cursor.moveToFirst()
                    cursor.getString(0)
                }
            val oneShotScheduled = migrated.query("SELECT scheduledTime FROM tasks WHERE id = 2")
                .use { cursor ->
                    cursor.moveToFirst()
                    cursor.isNull(0)
                }
            assertEquals(LocalTime.of(9, 30).toString(), scheduled)
            assertTrue(oneShotScheduled)
            migrated.close()
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun newV1Database(name: String): SupportSQLiteDatabase {
        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tasks` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, `notes` TEXT, `listKind` TEXT NOT NULL, " +
                        "`scheduleType` TEXT NOT NULL, `recurrence` TEXT, `dueAt` INTEGER, " +
                        "`softDueAt` INTEGER, `nagPolicy` TEXT NOT NULL, " +
                        "`repeatIntervalMinutes` INTEGER NOT NULL, `quietHoursStart` TEXT NOT NULL, " +
                        "`quietHoursEnd` TEXT NOT NULL, `repeatStopTime` TEXT, `maxRepeats` INTEGER, " +
                        "`createdAt` INTEGER NOT NULL, `archived` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `occurrences` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `taskId` INTEGER NOT NULL, " +
                        "`occurrenceDate` TEXT, `scheduledAt` INTEGER, `status` TEXT NOT NULL, " +
                        "`completedAt` INTEGER, `snoozedUntil` INTEGER, " +
                        "`createdAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`taskId`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_occurrences_taskId_occurrenceDate` " +
                        "ON `occurrences` (`taskId`, `occurrenceDate`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_occurrences_taskId` ON `occurrences` (`taskId`)",
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(callback)
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration).writableDatabase
    }

    private fun newV2Database(name: String = dbName): SupportSQLiteDatabase {
        val callback = object : SupportSQLiteOpenHelper.Callback(2) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `tasks` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`title` TEXT NOT NULL, `notes` TEXT, `listKind` TEXT NOT NULL, " +
                        "`scheduleType` TEXT NOT NULL, `recurrence` TEXT, `dueAt` INTEGER, " +
                        "`softDueAt` INTEGER, `nagPolicy` TEXT NOT NULL, " +
                        "`repeatIntervalMinutes` INTEGER NOT NULL, `quietHoursStart` TEXT NOT NULL, " +
                        "`quietHoursEnd` TEXT NOT NULL, `repeatStopTime` TEXT, `maxRepeats` INTEGER, " +
                        "`createdAt` INTEGER NOT NULL, `archived` INTEGER NOT NULL)",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `occurrences` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `taskId` INTEGER NOT NULL, " +
                        "`occurrenceDate` TEXT, `scheduledAt` INTEGER, `status` TEXT NOT NULL, " +
                        "`completedAt` INTEGER, `snoozedUntil` INTEGER, `lastNotifiedAt` INTEGER, " +
                        "`repeatCount` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`taskId`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_occurrences_taskId_occurrenceDate` " +
                        "ON `occurrences` (`taskId`, `occurrenceDate`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_occurrences_taskId` ON `occurrences` (`taskId`)",
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name)
            .callback(callback)
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(configuration).writableDatabase
    }

    private fun insertTask(
        id: Long,
        recurring: Boolean,
        dueAt: Long?,
        on: SupportSQLiteDatabase = db,
    ) {
        insertedDueAt[id] = dueAt
        val sql = "INSERT INTO tasks (id, title, notes, listKind, scheduleType, recurrence, dueAt, " +
            "softDueAt, nagPolicy, repeatIntervalMinutes, quietHoursStart, quietHoursEnd, " +
            "repeatStopTime, maxRepeats, createdAt, archived) " +
            "VALUES (?, ?, NULL, ?, ?, ?, ?, NULL, ?, 120, '22:00', '07:00', NULL, NULL, 0, 0)"
        val kind = if (recurring) "DAILY" else "TODO"
        val type = if (recurring) "RECURRING" else "ONE_SHOT"
        val recurrence = if (recurring) "daily" else null
        val nagPolicy = if (recurring) "REPEAT_UNTIL_DONE" else "ON_DUE"
        on.execSQL(
            sql,
            arrayOf<Any?>(id, "Task $id", kind, type, recurrence, dueAt, nagPolicy),
        )
    }

    private data class TaskRow(
        val id: Long,
        val scheduledTime: String?,
        val dueAtAfter: Long?,
    )

    private fun recurringRows(): List<TaskRow> = taskRows("RECURRING")

    private fun oneShotRows(): List<TaskRow> = taskRows("ONE_SHOT")

    private fun taskRows(type: String): List<TaskRow> {
        val rows = mutableListOf<TaskRow>()
        db.query("SELECT id, scheduledTime, dueAt FROM tasks WHERE scheduleType = '$type' ORDER BY id")
            .use { cursor ->
                while (cursor.moveToNext()) {
                    rows += TaskRow(
                        id = cursor.getLong(0),
                        scheduledTime = if (cursor.isNull(1)) null else cursor.getString(1),
                        dueAtAfter = if (cursor.isNull(2)) null else cursor.getLong(2),
                    )
                }
            }
        return rows
    }

    private fun columnNames(table: String): List<String> {
        val names = mutableListOf<String>()
        db.query("PRAGMA table_info(`$table`)").use { cursor ->
            while (cursor.moveToNext()) {
                names += cursor.getString(cursor.getColumnIndexOrThrow("name"))
            }
        }
        return names
    }

    private fun countRows(table: String): Int =
        db.query("SELECT COUNT(*) FROM `$table`").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private fun queryString(sql: String): String =
        db.query(sql).use { cursor ->
            cursor.moveToFirst()
            cursor.getString(0)
        }

    private fun millis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDate.of(year, month, day)
            .atTime(hour, minute)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
}
