package com.kimi.englishlessonapp.packs

import com.kimi.englishlessonapp.lesson.Lesson

data class ManifestLesson(
    val lessonKey: String,
    val number: Int,
    val file: String,
    val sha256: String,
)

/** Parsed, validated `manifest.json` (SPEC `.plpack`). */
data class PackManifest(
    val schemaVersion: Int,
    val minAppSchemaVersion: Int,
    val packId: String,
    val packVersion: SemVer,
    val title: String?,
    val createdAt: String?,
    val lessonCount: Int,
    val lessons: List<ManifestLesson>,
    /** Aggregate digest over ordered `lessonKey:sha256` lines (content track calls it `packSha256`). */
    val packSha256: String?,
)

data class ValidatedLesson(
    val manifestLesson: ManifestLesson,
    val lesson: Lesson,
    val rawJson: String,
)

/** A pack that has passed every validation rule and is ready to be written in one transaction. */
data class ValidatedPack(
    val manifest: PackManifest,
    val manifestJson: String,
    val lessons: List<ValidatedLesson>,
    val isBundled: Boolean,
    val aggregateSha256: String,
)
