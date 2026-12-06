package com.kimi.englishlessonapp.packs

import androidx.room.withTransaction
import com.kimi.englishlessonapp.content.CardDeriver
import com.kimi.englishlessonapp.content.DerivedCard
import com.kimi.englishlessonapp.content.DerivedGloss
import com.kimi.englishlessonapp.content.DuplicateCardException
import com.kimi.englishlessonapp.content.GlossDeriver
import com.kimi.englishlessonapp.data.local.AppDatabase
import com.kimi.englishlessonapp.data.local.content.CardEntity
import com.kimi.englishlessonapp.data.local.content.ContentDao
import com.kimi.englishlessonapp.data.local.content.GlossEntity
import com.kimi.englishlessonapp.data.local.content.LessonBodyEntity
import com.kimi.englishlessonapp.data.local.content.LessonEntity
import com.kimi.englishlessonapp.data.local.content.PackEntity
import com.kimi.englishlessonapp.data.local.overlay.OverlayDao
import com.kimi.englishlessonapp.srs.CardState
import com.kimi.englishlessonapp.srs.LearningState
import java.io.InputStream
import java.time.Instant

/** How a successful install related to what was already on disk (SPEC `.plpack` version semantics). */
enum class InstallAction {
    /** No pack with this `packId` was installed. */
    FRESH,

    /** Same `packVersion` as the installed pack: content reconciles idempotently. */
    REIMPORTED,

    /** Higher `packVersion`: content merged, overlays kept. */
    UPGRADED,
}

sealed interface InstallOutcome {
    data class Installed(
        val packId: String,
        val version: String,
        val lessonCount: Int,
        val cards: Int,
        val glosses: Int,
        val action: InstallAction = InstallAction.FRESH,
    ) : InstallOutcome

    data class Refused(
        val packId: String,
        val reason: String,
        val code: PackFailureCode = PackFailureCode.OTHER,
    ) : InstallOutcome
}

/**
 * Single installer for bundled and USB packs.
 *
 * Content is replaced in **one** Room transaction: delete children-first, insert parents-first,
 * `@Upsert` for updates, never SQLite `REPLACE`. Overlay rows are never deleted; a removed lesson's
 * cards become `orphaned` + `SUSPENDED` (state retained), and a returning card is un-orphaned.
 */
class PackInstaller(
    private val db: AppDatabase,
    private val validator: PlpackValidator = PlpackValidator(),
    private val clock: () -> Instant = { Instant.now() },
) {
    private val contentDao: ContentDao get() = db.contentDao()
    private val overlayDao: OverlayDao get() = db.overlayDao()

    suspend fun install(zipBytes: ByteArray, isBundled: Boolean): InstallOutcome =
        installValidated(validator.validate(zipBytes, isBundled))

    suspend fun installValidated(pack: ValidatedPack): InstallOutcome {
        val packId = pack.manifest.packId

        val installed = contentDao.getPack(packId)
        val installedVersion = installed?.packVersion?.let(SemVer::parseOrNull)
        if (installed != null && installedVersion != null && pack.manifest.packVersion < installedVersion) {
            return InstallOutcome.Refused(
                packId = packId,
                reason = "a newer version is installed (${installed.packVersion})",
                code = PackFailureCode.DOWNGRADE,
            )
        }
        val action = when {
            installed == null -> InstallAction.FRESH
            installedVersion != null && pack.manifest.packVersion > installedVersion -> InstallAction.UPGRADED
            else -> InstallAction.REIMPORTED
        }

        val ordered = pack.lessons.sortedBy { it.manifestLesson.number }
        val lessons = mutableListOf<LessonEntity>()
        val bodies = mutableListOf<LessonBodyEntity>()
        val cards = mutableListOf<DerivedCard>()
        val glosses = mutableListOf<DerivedGloss>()

        ordered.forEachIndexed { ordinal, validated ->
            val lesson = validated.lesson
            lessons += LessonEntity(
                packId = packId,
                lessonKey = lesson.lessonKey,
                number = lesson.number,
                title = lesson.title,
                level = lesson.level.token,
                block = lesson.block,
                cefrBlock = lesson.cefrBlock,
                timeMinutes = lesson.timeMinutes,
                grammarJobId = lesson.grammarJob.id,
                ordinal = ordinal,
            )
            bodies += LessonBodyEntity(
                packId = packId,
                lessonKey = lesson.lessonKey,
                body = validated.rawJson,
                title = lesson.title,
                level = lesson.level.token,
                block = lesson.block,
                number = lesson.number,
                ordinal = ordinal,
            )
            cards += try {
                CardDeriver.derive(packId, lesson)
            } catch (e: DuplicateCardException) {
                throw PackValidationException(
                    e.message ?: "duplicate card",
                    PackFailureCode.DUPLICATE_CARD,
                )
            }
            glosses += GlossDeriver.derive(packId, lesson)
        }

        val packEntity = PackEntity(
            packId = packId,
            packVersion = pack.manifest.packVersion.toString(),
            minAppSchemaVersion = pack.manifest.minAppSchemaVersion,
            installedAt = clock(),
            manifestJson = pack.manifestJson,
            isBundled = pack.isBundled || packId == PlpackValidator.CORE_PACK_ID,
        )
        val cardEntities = cards.map { it.toEntity() }
        val glossEntities = glosses.map { it.toEntity() }

        db.withTransaction {
            val oldCardKeys = contentDao.getCardKeys(packId)

            contentDao.deleteCards(packId)
            contentDao.deleteBodies(packId)
            contentDao.deleteGlosses(packId)
            contentDao.deleteLessons(packId)
            contentDao.deletePack(packId)

            contentDao.upsertPack(packEntity)
            if (lessons.isNotEmpty()) contentDao.upsertLessons(lessons)
            if (bodies.isNotEmpty()) contentDao.upsertBodies(bodies)
            if (glossEntities.isNotEmpty()) contentDao.upsertGlosses(glossEntities)
            if (cardEntities.isNotEmpty()) contentDao.upsertCards(cardEntities)

            applyOrphanTransitions(
                oldCardKeys = oldCardKeys,
                newCardKeys = cardEntities.map { it.cardKey },
            )
        }

        return InstallOutcome.Installed(
            packId = packId,
            version = pack.manifest.packVersion.toString(),
            lessonCount = ordered.size,
            cards = cardEntities.size,
            glosses = glossEntities.size,
            action = action,
        )
    }

    suspend fun install(input: InputStream, isBundled: Boolean): InstallOutcome =
        install(input.readBytes(), isBundled)

    /**
     * Uninstall semantics (SPEC S5): delete the pack's content rows (children-first) but **never**
     * silently delete progress. With [deleteProgress] the overlay rows for that pack's cards (plus
     * its `LessonProgress`/`LessonNote` rows) are removed; otherwise the card states are retained as
     * orphans and marked `SUSPENDED` so a later reinstall can reattach them.
     *
     * @return true when a pack with [packId] was installed.
     */
    suspend fun uninstall(packId: String, deleteProgress: Boolean = false): Boolean {
        val cardKeys = contentDao.getCardKeys(packId)
        var existed = false
        db.withTransaction {
            existed = contentDao.getPack(packId) != null

            contentDao.deleteCards(packId)
            contentDao.deleteBodies(packId)
            contentDao.deleteGlosses(packId)
            contentDao.deleteLessons(packId)
            contentDao.deletePack(packId)

            if (deleteProgress) {
                if (cardKeys.isNotEmpty()) {
                    deleteCardStatesChunked(cardKeys)
                    deleteReviewLogsChunked(cardKeys)
                }
                // Also purge overlay rows derived from lessons a prior re-import already removed:
                // those orphans are not in `cardKeys` (their content rows are gone) but still
                // belong to this pack.
                overlayDao.deleteCardStatesForPack(packId)
                overlayDao.deleteReviewLogsForPack(packId)
                overlayDao.deleteProgress(packId)
                overlayDao.deleteNotes(packId)
            } else if (cardKeys.isNotEmpty()) {
                val states = getCardStatesChunked(cardKeys)
                val orphaned = states.map { state ->
                    val prior = if (state.state == LearningState.SUSPENDED) state.priorState else state.state
                    state.copy(orphaned = true, priorState = prior, state = LearningState.SUSPENDED)
                }
                if (orphaned.isNotEmpty()) overlayDao.upsertCardStates(orphaned)
            }
        }
        return existed
    }

    private suspend fun applyOrphanTransitions(oldCardKeys: List<String>, newCardKeys: List<String>) {
        val newKeys = newCardKeys.toSet()
        val removed = oldCardKeys.filterNot { it in newKeys }
        if (removed.isNotEmpty()) {
            val states = getCardStatesChunked(removed)
            val orphaned = states.map { state ->
                val prior = if (state.state == LearningState.SUSPENDED) state.priorState else state.state
                state.copy(orphaned = true, priorState = prior, state = LearningState.SUSPENDED)
            }
            if (orphaned.isNotEmpty()) overlayDao.upsertCardStates(orphaned)
        }

        if (newCardKeys.isNotEmpty()) {
            val existing = getCardStatesChunked(newCardKeys)
            val restored = existing.filter { it.orphaned }.map { state ->
                state.copy(
                    orphaned = false,
                    state = state.priorState ?: LearningState.REVIEW,
                    priorState = null,
                )
            }
            if (restored.isNotEmpty()) overlayDao.upsertCardStates(restored)
        }
    }

    // A `cardKey IN (:keys)` query binds one SQLite variable per key. Older Android ships SQLite with
    // SQLITE_MAX_VARIABLE_NUMBER = 999, so a large pack (e.g. the 50-lesson core ladder, ~1500 cards)
    // overflows it. Split every list-keyed overlay query into safe chunks.
    private suspend fun getCardStatesChunked(cardKeys: List<String>): List<CardState> =
        cardKeys.chunked(SQLITE_VARIABLE_LIMIT).flatMap { overlayDao.getCardStates(it) }

    private suspend fun deleteCardStatesChunked(cardKeys: List<String>) {
        cardKeys.chunked(SQLITE_VARIABLE_LIMIT).forEach { overlayDao.deleteCardStates(it) }
    }

    private suspend fun deleteReviewLogsChunked(cardKeys: List<String>) {
        cardKeys.chunked(SQLITE_VARIABLE_LIMIT).forEach { overlayDao.deleteReviewLogs(it) }
    }

    private fun DerivedCard.toEntity() = CardEntity(
        cardKey = cardKey,
        packId = packId,
        lessonKey = lessonKey,
        type = type,
        prompt = prompt,
        answer = answer,
        audioText = audioText,
        sourceId = stableId,
        ordinal = ordinal,
    )

    private fun DerivedGloss.toEntity() = GlossEntity(
        packId = packId,
        lessonKey = lessonKey,
        glossKey = glossKey,
        kind = kind,
        body = body,
        freqRank = freqRank,
    )

    private companion object {
        /** Chunk size for list-keyed overlay queries; stays well under SQLite's 999-variable floor. */
        const val SQLITE_VARIABLE_LIMIT = 900
    }
}
