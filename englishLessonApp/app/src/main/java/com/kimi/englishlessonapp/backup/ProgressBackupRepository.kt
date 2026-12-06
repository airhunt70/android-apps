package com.kimi.englishlessonapp.backup

import androidx.room.withTransaction
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.prefs.PreferencesRepository
import kotlinx.coroutines.flow.first

/** How far an import got when the two stores (Room + DataStore) could not both be updated. */
enum class ApplyOutcome {
    /** Every overlay row **and** the preferences were applied. */
    APPLIED,

    /**
     * The overlay rows were applied but the preference write failed. The two stores are separate
     * (Room and DataStore) and **cannot be committed atomically**, so this is reported instead of a
     * false success.
     */
    PROGRESS_APPLIED_PREFS_FAILED,
}

/**
 * Room-backed progress backup: builds a [ProgressSnapshot] for export and applies an imported
 * snapshot in either **Merge** (default) or **Override** mode (SPEC "Backup & portability").
 *
 * The Room overlay replace and the DataStore preference write are **not atomic**: the overlay
 * transaction commits first, then the preferences are written. A preference failure after the
 * commit yields [ApplyOutcome.PROGRESS_APPLIED_PREFS_FAILED] rather than an unreported success.
 */
class ProgressBackupRepository(
    private val db: AppDatabase,
    private val preferencesRepository: PreferencesRepository,
) {
    private val overlayDao get() = db.overlayDao()

    suspend fun snapshot(): ProgressSnapshot = ProgressSnapshot(
        cardStates = overlayDao.getAllCardStates(),
        reviewLogs = overlayDao.getAllReviewLogs(),
        lessonProgress = overlayDao.getAllProgress(),
        lessonNotes = overlayDao.getAllNotes(),
        preferences = preferencesRepository.preferences.first(),
    )

    /**
     * Merge policy: newer wins per key, `ReviewLog` de-duplicated. **Local preferences are kept** —
     * a merge never rewrites `role`, voice, or the slow rate; only **Override** applies the file's.
     */
    suspend fun applyMerge(incoming: ProgressSnapshot): ApplyOutcome {
        db.withTransaction {
            val states = ProgressMerge.cardStatesToUpsert(overlayDao.getAllCardStates(), incoming.cardStates)
            if (states.isNotEmpty()) overlayDao.upsertCardStates(states)

            val logs = ProgressMerge.reviewLogsToInsert(overlayDao.getAllReviewLogs(), incoming.reviewLogs)
            if (logs.isNotEmpty()) overlayDao.insertReviewLogs(logs)

            val progress = ProgressMerge.progressToUpsert(overlayDao.getAllProgress(), incoming.lessonProgress)
            if (progress.isNotEmpty()) overlayDao.upsertProgressList(progress)

            val notes = ProgressMerge.notesToUpsert(overlayDao.getAllNotes(), incoming.lessonNotes)
            if (notes.isNotEmpty()) overlayDao.upsertNotes(notes)
        }
        return ApplyOutcome.APPLIED
    }

    /**
     * Override policy: replace every overlay row with the file's contents exactly. Preferences are
     * taken from the file for every key it carries; keys the file omits keep their local values, so
     * a pre-onboarding export cannot reset the local role or onboarding flag (F6).
     */
    suspend fun applyOverride(incoming: ProgressSnapshot): ApplyOutcome {
        db.withTransaction {
            overlayDao.deleteAllReviewLogs()
            overlayDao.deleteAllCardStates()
            overlayDao.deleteAllProgress()
            overlayDao.deleteAllNotes()

            if (incoming.cardStates.isNotEmpty()) overlayDao.upsertCardStates(incoming.cardStates)
            if (incoming.reviewLogs.isNotEmpty()) {
                overlayDao.insertReviewLogs(incoming.reviewLogs.map { it.copy(id = 0) })
            }
            if (incoming.lessonProgress.isNotEmpty()) overlayDao.upsertProgressList(incoming.lessonProgress)
            if (incoming.lessonNotes.isNotEmpty()) overlayDao.upsertNotes(incoming.lessonNotes)
        }
        val applied = preferencesRepository.applyPreferences(
            incoming.preferencesPreservingLocal(preferencesRepository.preferences.first()),
        )
        return if (applied) ApplyOutcome.APPLIED else ApplyOutcome.PROGRESS_APPLIED_PREFS_FAILED
    }
}
