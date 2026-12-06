package com.kimi.englishlessonapp.data.local.overlay

import androidx.annotation.VisibleForTesting
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import com.kimi.englishlessonapp.srs.CardState
import com.kimi.englishlessonapp.srs.ReviewLog
import kotlinx.coroutines.flow.Flow

@Dao
interface OverlayDao {
    @Query("SELECT * FROM card_states WHERE cardKey = :cardKey")
    suspend fun getCardState(cardKey: String): CardState?

    @Query("SELECT * FROM card_states WHERE cardKey IN (:cardKeys)")
    suspend fun getCardStates(cardKeys: List<String>): List<CardState>

    @Query("SELECT * FROM card_states")
    suspend fun getAllCardStates(): List<CardState>

    @Query("SELECT * FROM card_states WHERE orphaned = 1 ORDER BY cardKey ASC")
    fun observeOrphaned(): Flow<List<CardState>>

    @Upsert
    suspend fun upsertCardState(state: CardState)

    @Upsert
    suspend fun upsertCardStates(states: List<CardState>)

    @Query("DELETE FROM card_states WHERE cardKey IN (:cardKeys)")
    suspend fun deleteCardStates(cardKeys: List<String>)

    @Query("DELETE FROM card_states")
    suspend fun deleteAllCardStates()

    @Insert
    suspend fun insertReviewLog(log: ReviewLog): Long

    @Insert
    suspend fun insertReviewLogs(logs: List<ReviewLog>): List<Long>

    @Query("SELECT * FROM review_logs ORDER BY reviewedAt ASC, id ASC")
    suspend fun getAllReviewLogs(): List<ReviewLog>

    @Query("DELETE FROM review_logs")
    suspend fun deleteAllReviewLogs()

    /** Card states whose key belongs to [packId] (key format `<packId>/<lessonKey>/<type>/<id>`). */
    @Query("DELETE FROM card_states WHERE substr(cardKey, 1, instr(cardKey, '/') - 1) = :packId")
    suspend fun deleteCardStatesForPack(packId: String)

    /** Review logs whose card key belongs to [packId]. */
    @Query("DELETE FROM review_logs WHERE substr(cardKey, 1, instr(cardKey, '/') - 1) = :packId")
    suspend fun deleteReviewLogsForPack(packId: String)

    @Query("DELETE FROM review_logs WHERE cardKey IN (:cardKeys)")
    suspend fun deleteReviewLogs(cardKeys: List<String>)

    @Query("DELETE FROM review_logs WHERE id = :id")
    suspend fun deleteReviewLog(id: Long)

    @Upsert
    suspend fun upsertProgress(progress: LessonProgress)

    @Upsert
    suspend fun upsertProgressList(progress: List<LessonProgress>)

    @Query("SELECT * FROM lesson_progress ORDER BY packId ASC, lessonKey ASC")
    suspend fun getAllProgress(): List<LessonProgress>

    @Query("SELECT * FROM lesson_progress ORDER BY packId ASC, lessonKey ASC")
    fun observeProgress(): Flow<List<LessonProgress>>

    @Query("SELECT * FROM lesson_progress WHERE packId = :packId AND lessonKey = :lessonKey")
    suspend fun getProgress(packId: String, lessonKey: String): LessonProgress?

    @Query(
        "SELECT * FROM lesson_progress WHERE status = 'IN_PROGRESS' " +
            "ORDER BY lastViewedAt DESC, packId ASC, lessonKey ASC LIMIT 1",
    )
    fun observeMostRecentInProgress(): Flow<LessonProgress?>

    @Query(
        "SELECT * FROM lesson_progress WHERE status = 'IN_PROGRESS' " +
            "ORDER BY lastViewedAt DESC, packId ASC, lessonKey ASC LIMIT 1",
    )
    suspend fun getMostRecentInProgress(): LessonProgress?

    @Query("DELETE FROM lesson_progress WHERE packId = :packId")
    suspend fun deleteProgress(packId: String)

    @Query("DELETE FROM lesson_progress")
    suspend fun deleteAllProgress()

    @Upsert
    suspend fun upsertNotes(notes: List<LessonNote>)

    @Query("SELECT * FROM lesson_notes ORDER BY packId ASC, lessonKey ASC")
    suspend fun getAllNotes(): List<LessonNote>

    @Query("DELETE FROM lesson_notes WHERE packId = :packId")
    suspend fun deleteNotes(packId: String)

    @Query("DELETE FROM lesson_notes")
    suspend fun deleteAllNotes()

    // --- Test-only inspection surface -------------------------------------
    // These methods exist only so tests can inspect overlay rows through the real DAO
    // implementation (Room). No production code calls them; production uses the
    // getAll*/observe*/upsert*(plural)/delete surface above.
    @VisibleForTesting
    @Query("SELECT * FROM review_logs WHERE cardKey = :cardKey ORDER BY reviewedAt DESC, id DESC")
    suspend fun getReviewLogs(cardKey: String): List<ReviewLog>

    @VisibleForTesting
    @Upsert
    suspend fun upsertNote(note: LessonNote)

    @VisibleForTesting
    @Query("SELECT * FROM lesson_notes WHERE packId = :packId AND lessonKey = :lessonKey")
    suspend fun getNote(packId: String, lessonKey: String): LessonNote?
}
