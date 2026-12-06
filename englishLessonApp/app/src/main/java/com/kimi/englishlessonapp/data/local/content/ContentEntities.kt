package com.kimi.englishlessonapp.data.local.content

import androidx.room.Entity
import androidx.room.Index
import com.kimi.englishlessonapp.content.CardType
import com.kimi.englishlessonapp.content.GlossKind
import java.time.Instant

/** Pack content row, replaced on re-import (SPEC content tables). Keyed by `packId`. */
@Entity(tableName = "packs")
data class PackEntity(
    @androidx.room.PrimaryKey val packId: String,
    val packVersion: String,
    val minAppSchemaVersion: Int,
    val installedAt: Instant,
    val manifestJson: String,
    val isBundled: Boolean,
)

/** Lesson summary/index row. Keyed by `(packId, lessonKey)`. */
@Entity(
    tableName = "lessons",
    primaryKeys = ["packId", "lessonKey"],
    indices = [Index("packId")],
)
data class LessonEntity(
    val packId: String,
    val lessonKey: String,
    val number: Int,
    val title: String,
    val level: String,
    val block: Int,
    val cefrBlock: String?,
    val timeMinutes: Int?,
    val grammarJobId: String,
    val ordinal: Int,
)

/**
 * The single source of lesson content: the full validated lesson JSON plus convenience indexed
 * columns for listing/sorting without parsing the body. Keyed by `(packId, lessonKey)`.
 */
@Entity(
    tableName = "lesson_bodies",
    primaryKeys = ["packId", "lessonKey"],
    indices = [Index("packId")],
)
data class LessonBodyEntity(
    val packId: String,
    val lessonKey: String,
    val body: String,
    val title: String,
    val level: String,
    val block: Int,
    val number: Int,
    val ordinal: Int,
)

/** Derived card content. Globally keyed by `cardKey`; never referenced by overlay tables. */
@Entity(
    tableName = "cards",
    primaryKeys = ["cardKey"],
    indices = [Index("packId"), Index(value = ["packId", "lessonKey"])],
)
data class CardEntity(
    val cardKey: String,
    val packId: String,
    val lessonKey: String,
    val type: CardType,
    val prompt: String,
    val answer: String,
    val audioText: String?,
    val sourceId: String,
    val ordinal: Int,
)

/** Derived gloss content. Keyed by `(packId, lessonKey, glossKey)`. */
@Entity(
    tableName = "glosses",
    primaryKeys = ["packId", "lessonKey", "glossKey"],
    indices = [Index("packId")],
)
data class GlossEntity(
    val packId: String,
    val lessonKey: String,
    val glossKey: String,
    val kind: GlossKind,
    val body: String,
    val freqRank: Int?,
)
