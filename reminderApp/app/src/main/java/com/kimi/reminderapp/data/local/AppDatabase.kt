package com.kimi.reminderapp.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.kimi.reminderapp.domain.ReminderSchedule
import java.time.ZoneId

@Database(
    entities = [TaskEntity::class, OccurrenceEntity::class],
    version = 3,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao

    abstract fun occurrenceDao(): OccurrenceDao

    companion object {
        private const val NAME = "reminderapp.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE occurrences ADD COLUMN lastNotifiedAt INTEGER")
                db.execSQL(
                    "ALTER TABLE occurrences ADD COLUMN repeatCount INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tasks ADD COLUMN scheduledTime TEXT")
                val zone = ZoneId.systemDefault()
                // Materialize (id, dueAt) pairs before writing: mutating `tasks` while a cursor
                // over that table is open is undefined behavior.
                val recurring = mutableListOf<Pair<Long, Long>>()
                db.query(
                    "SELECT id, dueAt FROM tasks " +
                        "WHERE scheduleType = 'RECURRING' AND dueAt IS NOT NULL",
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        recurring += cursor.getLong(0) to cursor.getLong(1)
                    }
                }
                recurring.forEach { (id, dueAt) ->
                    val scheduledTime = ReminderSchedule.localTimeOf(dueAt, zone).toString()
                    // Recurring tasks keep their wall-clock time in scheduledTime; dueAt must
                    // stay null for them (SPEC data model), so clear the migrated anchor.
                    db.execSQL(
                        "UPDATE tasks SET scheduledTime = ?, dueAt = NULL WHERE id = ?",
                        arrayOf<Any?>(scheduledTime, id),
                    )
                }
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    NAME,
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
    }
}
