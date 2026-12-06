package com.kimi.englishlessonapp.data.local.content

import androidx.annotation.VisibleForTesting
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ContentDao {
    @Query("SELECT * FROM packs ORDER BY isBundled DESC, packId ASC")
    fun observePacks(): Flow<List<PackEntity>>

    @Query("SELECT * FROM packs WHERE packId = :packId")
    suspend fun getPack(packId: String): PackEntity?

    @Query("SELECT * FROM lessons ORDER BY packId ASC, ordinal ASC")
    fun observeLessons(): Flow<List<LessonEntity>>

    @Query("SELECT * FROM lesson_bodies WHERE packId = :packId AND lessonKey = :lessonKey")
    suspend fun getBody(packId: String, lessonKey: String): LessonBodyEntity?

    @Query("SELECT cardKey FROM cards WHERE packId = :packId")
    suspend fun getCardKeys(packId: String): List<String>

    @Query("SELECT * FROM cards ORDER BY packId ASC, lessonKey ASC, ordinal ASC")
    suspend fun getAllCards(): List<CardEntity>

    @Upsert
    suspend fun upsertPack(pack: PackEntity)

    @Upsert
    suspend fun upsertLessons(lessons: List<LessonEntity>)

    @Upsert
    suspend fun upsertBodies(bodies: List<LessonBodyEntity>)

    @Upsert
    suspend fun upsertCards(cards: List<CardEntity>)

    @Upsert
    suspend fun upsertGlosses(glosses: List<GlossEntity>)

    @Query("DELETE FROM cards WHERE packId = :packId")
    suspend fun deleteCards(packId: String)

    @Query("DELETE FROM lesson_bodies WHERE packId = :packId")
    suspend fun deleteBodies(packId: String)

    @Query("DELETE FROM glosses WHERE packId = :packId")
    suspend fun deleteGlosses(packId: String)

    @Query("DELETE FROM lessons WHERE packId = :packId")
    suspend fun deleteLessons(packId: String)

    @Query("DELETE FROM packs WHERE packId = :packId")
    suspend fun deletePack(packId: String)

    // --- Test-only inspection queries -------------------------------------
    // These queries exist only so tests can inspect pack content rows through the real DAO
    // implementation. No production code calls them; app behaviour uses the observe/upsert/
    // delete surface above.
    @VisibleForTesting
    @Query("SELECT * FROM packs")
    suspend fun getPacks(): List<PackEntity>

    @VisibleForTesting
    @Query("SELECT * FROM cards WHERE packId = :packId ORDER BY ordinal ASC")
    suspend fun getCards(packId: String): List<CardEntity>

    @VisibleForTesting
    @Query("SELECT * FROM cards WHERE packId = :packId AND lessonKey = :lessonKey ORDER BY ordinal ASC")
    suspend fun getCardsForLesson(packId: String, lessonKey: String): List<CardEntity>

    @VisibleForTesting
    @Query("SELECT * FROM glosses WHERE packId = :packId AND lessonKey = :lessonKey ORDER BY glossKey ASC")
    suspend fun getGlosses(packId: String, lessonKey: String): List<GlossEntity>
}
