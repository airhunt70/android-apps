package com.kimi.englishlessonapp.packs

/**
 * Machine-readable reason a pack was rejected. The importer surfaces a specific message per code
 * (SPEC "Failure modes"); [PackValidationException] carries one, and the UI maps it to copy.
 */
enum class PackFailureCode {
    /** Chosen file is not a `.plpack` by extension. */
    WRONG_FILE_TYPE,

    /** Chosen file does not start with a zip local-file header. */
    NOT_A_ZIP,

    /** Chosen file could not be read (revoked grant, I/O error). */
    READ_FAILED,

    /** Archive exceeds the size cap (declared or on expansion). */
    SIZE_CAP,

    /** Absolute path, `..`, backslash, symlink, or another unsafe entry. */
    UNSAFE_ENTRY,

    /** Entry is not on the allow-list. */
    NOT_ALLOWED_ENTRY,

    /** The same entry name appears twice. */
    DUPLICATE_ENTRY,

    /** `manifest.json` is absent. */
    MISSING_MANIFEST,

    /** Manifest or lesson JSON could not be parsed / violates the strict schema. */
    MALFORMED_JSON,

    /** Pack `schemaVersion` is not one the app knows. */
    UNKNOWN_SCHEMA,

    /** Pack `minAppSchemaVersion` is newer than the app — "update the app". */
    NEEDS_NEWER_APP,

    /** `packId` violates `^[a-z0-9._-]+$`. */
    INVALID_PACK_ID,

    /** Imported pack claims the reserved `core` id. */
    RESERVED_PACK_ID,

    /** `packVersion` is not SemVer. */
    INVALID_VERSION,

    /** Duplicate `lessonKey` or `number` within one pack. */
    DUPLICATE_LESSON,

    /** Pack contains zero lessons. */
    EMPTY_PACK,

    /** A lesson file listed in the manifest is missing, or an unlisted lesson file is present. */
    MISSING_LESSON_FILE,

    /** A lesson's `sha256` does not match the manifest. */
    CHECKSUM_MISMATCH,

    /** A lesson body failed the strict lesson schema. */
    INVALID_LESSON,

    /** Duplicate `(type, stableId)` card within a lesson. */
    DUPLICATE_CARD,

    /** Installed pack is a newer SemVer; the import is refused. */
    DOWNGRADE,

    /** Any rejection not yet given a dedicated code. */
    OTHER,
}
