package com.kimi.englishlessonapp.data.local

import androidx.room.TypeConverter
import com.kimi.englishlessonapp.content.CardType
import com.kimi.englishlessonapp.content.GlossKind
import com.kimi.englishlessonapp.data.local.overlay.LessonStatus
import com.kimi.englishlessonapp.srs.Grade
import com.kimi.englishlessonapp.srs.LearningState
import java.time.Instant

/**
 * Explicit converters: `Instant` <-> epoch-millis `Long` and every enum <-> its stable string.
 * Being explicit (rather than relying on Room's enum handling) keeps the persisted values pinned
 * by [CardType.key] / [GlossKind.key] and the enum names.
 */
class Converters {
    @TypeConverter
    fun fromInstant(value: Instant?): Long? = value?.toEpochMilli()

    @TypeConverter
    fun toInstant(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)

    @TypeConverter
    fun fromCardType(value: CardType): String = value.key

    @TypeConverter
    fun toCardType(value: String): CardType =
        CardType.fromKey(value) ?: error("Unknown CardType '$value'")

    @TypeConverter
    fun fromGlossKind(value: GlossKind): String = value.key

    @TypeConverter
    fun toGlossKind(value: String): GlossKind =
        GlossKind.entries.firstOrNull { it.key == value } ?: error("Unknown GlossKind '$value'")

    @TypeConverter
    fun fromLearningState(value: LearningState): String = value.name

    @TypeConverter
    fun toLearningState(value: String): LearningState = LearningState.valueOf(value)

    @TypeConverter
    fun fromGrade(value: Grade): String = value.name

    @TypeConverter
    fun toGrade(value: String): Grade = Grade.valueOf(value)

    @TypeConverter
    fun fromLessonStatus(value: LessonStatus): String = value.name

    @TypeConverter
    fun toLessonStatus(value: String): LessonStatus = LessonStatus.valueOf(value)
}
