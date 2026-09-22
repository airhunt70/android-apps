package com.kimi.polishlessonapp.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.kimi.polishlessonapp.data.local.content.CardEntity
import com.kimi.polishlessonapp.data.local.content.ContentDao
import com.kimi.polishlessonapp.data.local.content.GlossEntity
import com.kimi.polishlessonapp.data.local.content.LessonBodyEntity
import com.kimi.polishlessonapp.data.local.content.LessonEntity
import com.kimi.polishlessonapp.data.local.content.PackEntity
import com.kimi.polishlessonapp.data.local.overlay.LessonNote
import com.kimi.polishlessonapp.data.local.overlay.LessonProgress
import com.kimi.polishlessonapp.data.local.overlay.OverlayDao
import com.kimi.polishlessonapp.srs.CardState
import com.kimi.polishlessonapp.srs.ReviewLog

/**
 * Single Room database holding two clearly separated stores: pack **content** (disposable,
 * replaced on import) and **overlay** user state (durable, never destroyed by import).
 *
 * `exportSchema = true` with checked-in schemas under `app/schemas`; **never**
 * `fallbackToDestructiveMigration()` (SPEC locked decision #12).
 */
@Database(
    entities = [
        PackEntity::class,
        LessonEntity::class,
        LessonBodyEntity::class,
        CardEntity::class,
        GlossEntity::class,
        CardState::class,
        ReviewLog::class,
        LessonProgress::class,
        LessonNote::class,
    ],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun contentDao(): ContentDao

    abstract fun overlayDao(): OverlayDao

    companion object {
        const val NAME = "polishlessonapp.db"

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    NAME,
                ).build().also { instance = it }
            }
    }
}
