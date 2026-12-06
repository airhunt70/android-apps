package com.kimi.englishlessonapp.packs

import com.kimi.englishlessonapp.json.Json
import com.kimi.englishlessonapp.json.JsonParseException
import com.kimi.englishlessonapp.json.JsonValue
import com.kimi.englishlessonapp.lesson.LessonParser
import com.kimi.englishlessonapp.lesson.LessonValidationException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Validates a `.plpack` zip strictly **before** any row is written. One code path is used for the
 * bundled core pack and USB add-ons.
 *
 * Rules (SPEC `.plpack`): size cap, zip allow-list, path safety incl. symlinks, manifest schema,
 * reserved `core` packId, SemVer, `minAppSchemaVersion`, per-lesson `sha256`, strict lesson schema,
 * unique `lessonKey`/`number`, and zero-lesson rejection.
 */
class PlpackValidator(
    private val maxBytes: Int = DEFAULT_MAX_BYTES,
    private val knownSchemaVersion: Int = KNOWN_PACK_SCHEMA_VERSION,
) {
    fun validate(zipBytes: ByteArray, isBundled: Boolean): ValidatedPack {
        if (zipBytes.size > maxBytes) {
            throw PackValidationException(
                "pack exceeds the $maxBytes-byte size cap",
                PackFailureCode.SIZE_CAP,
            )
        }

        val entries = ZipSafety.entries(zipBytes)
        val seenNames = mutableSetOf<String>()
        for (entry in entries) {
            if (entry.isSymlink) {
                throw PackValidationException(
                    "unsafe zip entry (symlink): ${entry.name}",
                    PackFailureCode.UNSAFE_ENTRY,
                )
            }
            if (!ZipSafety.isSafeName(entry.name)) {
                throw PackValidationException(
                    "unsafe zip entry: ${entry.name}",
                    PackFailureCode.UNSAFE_ENTRY,
                )
            }
            if (!seenNames.add(entry.name)) {
                throw PackValidationException(
                    "duplicate zip entry: ${entry.name}",
                    PackFailureCode.DUPLICATE_ENTRY,
                )
            }
            if (entry.isDirectory) continue
            if (!isAllowedEntry(entry.name)) {
                throw PackValidationException(
                    "entry is not on the allow-list: ${entry.name}",
                    PackFailureCode.NOT_ALLOWED_ENTRY,
                )
            }
        }

        val files = extract(zipBytes, entries)
        val manifestJson = files["manifest.json"]?.toString(Charsets.UTF_8)
            ?: throw PackValidationException(
                "pack is missing manifest.json",
                PackFailureCode.MISSING_MANIFEST,
            )
        val manifest = parseManifest(manifestJson, isBundled)

        val expectedFiles = manifest.lessons.map { it.file }.toSet()
        val actualFiles = files.keys
            .filter { it.startsWith("lessons/") && it.endsWith(".json") }
            .toSet()
        val unlisted = actualFiles - expectedFiles
        if (unlisted.isNotEmpty()) {
            throw PackValidationException(
                "lesson file(s) not listed in manifest: ${unlisted.sorted()}",
                PackFailureCode.MISSING_LESSON_FILE,
            )
        }
        val missing = expectedFiles - files.keys
        if (missing.isNotEmpty()) {
            throw PackValidationException(
                "manifest lists missing lesson file(s): ${missing.sorted()}",
                PackFailureCode.MISSING_LESSON_FILE,
            )
        }

        val validatedLessons = manifest.lessons.map { manifestLesson ->
            val bytes = files[manifestLesson.file]
                ?: throw PackValidationException("missing lesson file: ${manifestLesson.file}")
            val actualSha = Hashing.sha256Hex(bytes)
            if (!actualSha.equals(manifestLesson.sha256, ignoreCase = true)) {
                throw PackValidationException(
                    "sha256 mismatch for ${manifestLesson.file}: expected ${manifestLesson.sha256}, got $actualSha",
                    PackFailureCode.CHECKSUM_MISMATCH,
                )
            }
            val rawJson = bytes.toString(Charsets.UTF_8)
            val lesson = try {
                LessonParser.parse(rawJson)
            } catch (e: LessonValidationException) {
                throw PackValidationException(
                    "invalid lesson ${manifestLesson.file}: ${e.message}",
                    PackFailureCode.INVALID_LESSON,
                )
            }
            if (lesson.lessonKey != manifestLesson.lessonKey) {
                throw PackValidationException(
                    "lesson ${manifestLesson.file} has lessonKey '${lesson.lessonKey}', " +
                        "manifest says '${manifestLesson.lessonKey}'",
                    PackFailureCode.INVALID_LESSON,
                )
            }
            if (lesson.number != manifestLesson.number) {
                throw PackValidationException(
                    "lesson ${manifestLesson.file} has number ${lesson.number}, " +
                        "manifest says ${manifestLesson.number}",
                    PackFailureCode.INVALID_LESSON,
                )
            }
            ValidatedLesson(manifestLesson, lesson, rawJson)
        }

        val aggregate = aggregateSha256(validatedLessons)
        manifest.packSha256?.let { declared ->
            if (!declared.equals(aggregate, ignoreCase = true)) {
                throw PackValidationException(
                    "packSha256 aggregate mismatch",
                    PackFailureCode.CHECKSUM_MISMATCH,
                )
            }
        }

        return ValidatedPack(
            manifest = manifest,
            manifestJson = manifestJson,
            lessons = validatedLessons,
            isBundled = isBundled,
            aggregateSha256 = aggregate,
        )
    }

    private fun isAllowedEntry(name: String): Boolean =
        name == "manifest.json" ||
            (name.startsWith("lessons/") && name.endsWith(".json")) ||
            name.startsWith("audio/")

    /**
     * Reads the archive with [ZipInputStream] (which walks local file headers, not the central
     * directory) and cross-checks the walked names/order against the validated central directory.
     * A local entry the central directory does not list, or a name/order mismatch, rejects the
     * pack fail closed, so extraction can never see more than the allow-list walk validated.
     */
    private fun extract(zip: ByteArray, centralEntries: List<ZipDirEntry>): Map<String, ByteArray> {
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        var index = 0
        ZipInputStream(ByteArrayInputStream(zip)).use { stream ->
            var entry = stream.nextEntry
            while (entry != null) {
                val expected = centralEntries.getOrNull(index)
                if (expected == null || entry.name != expected.name) {
                    throw PackValidationException(
                        "zip entry set does not match the central directory: " +
                            "expected ${expected?.name ?: "<end>"}, got ${entry.name}",
                        PackFailureCode.UNSAFE_ENTRY,
                    )
                }
                index++
                if (!entry.isDirectory) {
                    val bytes = readBounded(stream, maxBytes - total)
                    total += bytes.size
                    files[entry.name] = bytes
                }
                stream.closeEntry()
                entry = stream.nextEntry
            }
        }
        if (index != centralEntries.size) {
            throw PackValidationException(
                "zip entry set does not match the central directory: " +
                    "extracted $index entries, central directory has ${centralEntries.size}",
                PackFailureCode.UNSAFE_ENTRY,
            )
        }
        return files
    }

    private fun readBounded(input: InputStream, limit: Long): ByteArray {
        if (limit <= 0) {
            throw PackValidationException("pack expands beyond the size cap", PackFailureCode.SIZE_CAP)
        }
        val output = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (true) {
            val read = input.read(chunk)
            if (read < 0) break
            output.write(chunk, 0, read)
            if (output.size().toLong() > limit) {
                throw PackValidationException("pack expands beyond the size cap", PackFailureCode.SIZE_CAP)
            }
        }
        return output.toByteArray()
    }

    private fun parseManifest(json: String, isBundled: Boolean): PackManifest {
        val root = try {
            Json.parse(json)
        } catch (e: JsonParseException) {
            throw PackValidationException(
                "invalid manifest.json: ${e.message}",
                PackFailureCode.MALFORMED_JSON,
            )
        }
        val obj = root as? JsonValue.Obj
            ?: throw PackValidationException(
                "manifest.json must be an object",
                PackFailureCode.MALFORMED_JSON,
            )
        rejectUnknown(obj, MANIFEST_KEYS, "manifest")

        val schemaVersion = requiredInt(obj, "schemaVersion", "manifest")
        if (schemaVersion != knownSchemaVersion) {
            throw PackValidationException(
                "unknown pack schemaVersion $schemaVersion",
                PackFailureCode.UNKNOWN_SCHEMA,
            )
        }
        val minAppSchemaVersion = requiredInt(obj, "minAppSchemaVersion", "manifest")
        if (minAppSchemaVersion > knownSchemaVersion) {
            throw PackValidationException(
                "pack requires a newer app (minAppSchemaVersion $minAppSchemaVersion)",
                PackFailureCode.NEEDS_NEWER_APP,
            )
        }

        val packId = requiredString(obj, "packId", "manifest")
        if (!PACK_ID_PATTERN.matches(packId)) {
            throw PackValidationException(
                "packId '$packId' must match ^[a-z0-9._-]+$",
                PackFailureCode.INVALID_PACK_ID,
            )
        }
        if (!isBundled && packId == CORE_PACK_ID) {
            throw PackValidationException(
                "packId '$CORE_PACK_ID' is reserved for the bundled pack",
                PackFailureCode.RESERVED_PACK_ID,
            )
        }

        val packVersionText = requiredString(obj, "packVersion", "manifest")
        val packVersion = SemVer.parseOrNull(packVersionText)
            ?: throw PackValidationException(
                "invalid packVersion '$packVersionText'",
                PackFailureCode.INVALID_VERSION,
            )

        val lessonCount = requiredInt(obj, "lessonCount", "manifest")
        val lessonsArray = requiredArray(obj, "lessons", "manifest")
        val lessons = lessonsArray.mapIndexed { index, item ->
            parseManifestLesson(item, "manifest.lessons[$index]")
        }
        if (lessonCount != lessons.size) {
            throw PackValidationException(
                "lessonCount $lessonCount does not match lessons[] size ${lessons.size}",
                PackFailureCode.MALFORMED_JSON,
            )
        }
        val keys = lessons.map { it.lessonKey }
        if (keys.toSet().size != keys.size) {
            throw PackValidationException(
                "duplicate lessonKey within pack",
                PackFailureCode.DUPLICATE_LESSON,
            )
        }
        val numbers = lessons.map { it.number }
        if (numbers.toSet().size != numbers.size) {
            throw PackValidationException(
                "duplicate lesson number within pack",
                PackFailureCode.DUPLICATE_LESSON,
            )
        }
        if (lessons.isEmpty()) {
            throw PackValidationException("pack contains zero lessons", PackFailureCode.EMPTY_PACK)
        }

        return PackManifest(
            schemaVersion = schemaVersion,
            minAppSchemaVersion = minAppSchemaVersion,
            packId = packId,
            packVersion = packVersion,
            title = optionalString(obj, "title"),
            createdAt = optionalString(obj, "createdAt"),
            lessonCount = lessonCount,
            lessons = lessons,
            packSha256 = optionalString(obj, "packSha256") ?: optionalString(obj, "aggregateSha256"),
        )
    }

    private fun parseManifestLesson(value: JsonValue, path: String): ManifestLesson {
        val obj = value as? JsonValue.Obj
            ?: throw PackValidationException("$path must be an object")
        rejectUnknown(obj, MANIFEST_LESSON_KEYS, path)
        val lessonKey = requiredString(obj, "lessonKey", path)
        if (!LESSON_KEY_PATTERN.matches(lessonKey)) {
            throw PackValidationException("$path.lessonKey '$lessonKey' must match ^lsn[0-9]+$")
        }
        val number = requiredInt(obj, "number", path)
        if (number < 1) throw PackValidationException("$path.number must be >= 1")
        val file = requiredString(obj, "file", path)
        if (!LESSON_FILE_PATTERN.matches(file)) {
            throw PackValidationException("$path.file '$file' must match lessons/*.json")
        }
        val sha256 = requiredString(obj, "sha256", path)
        if (!SHA256_PATTERN.matches(sha256)) {
            throw PackValidationException("$path.sha256 must be 64 hex characters")
        }
        return ManifestLesson(lessonKey = lessonKey, number = number, file = file, sha256 = sha256)
    }

    private fun aggregateSha256(lessons: List<ValidatedLesson>): String {
        // Content-track contract: digest over the ordered `lessonKey:sha256` lines.
        val material = lessons.joinToString(separator = "") {
            "${it.manifestLesson.lessonKey}:${it.manifestLesson.sha256}\n"
        }
        return Hashing.sha256Hex(material)
    }

    private fun rejectUnknown(obj: JsonValue.Obj, allowed: Set<String>, path: String) {
        obj.fields.keys.firstOrNull { it !in allowed }?.let {
            throw PackValidationException("$path: unknown property '$it'")
        }
    }

    private fun requiredString(obj: JsonValue.Obj, key: String, path: String): String =
        (obj[key] as? JsonValue.Str)?.value
            ?: throw PackValidationException("$path.$key must be a string")

    private fun optionalString(obj: JsonValue.Obj, key: String): String? =
        when (val value = obj[key]) {
            null, JsonValue.Null -> null
            is JsonValue.Str -> value.value
            else -> throw PackValidationException("manifest.$key must be a string or null")
        }

    private fun requiredInt(obj: JsonValue.Obj, key: String, path: String): Int {
        val number = obj[key] as? JsonValue.Num
            ?: throw PackValidationException("$path.$key must be an integer")
        return number.toIntExact()
            ?: throw PackValidationException("$path.$key must be an integer")
    }

    private fun requiredArray(obj: JsonValue.Obj, key: String, path: String): List<JsonValue> =
        (obj[key] as? JsonValue.Arr)?.items
            ?: throw PackValidationException("$path.$key must be an array")

    companion object {
        const val KNOWN_PACK_SCHEMA_VERSION = 1
        const val CORE_PACK_ID = "core"
        const val DEFAULT_MAX_BYTES = 32 * 1024 * 1024

        private val PACK_ID_PATTERN = Regex("^[a-z0-9._-]+$")
        private val LESSON_KEY_PATTERN = Regex("^lsn[0-9]+$")
        private val LESSON_FILE_PATTERN = Regex("^lessons/[A-Za-z0-9._-]+\\.json$")
        private val SHA256_PATTERN = Regex("^[0-9a-fA-F]{64}$")
        private val MANIFEST_KEYS = setOf(
            "schemaVersion", "minAppSchemaVersion", "packId", "packVersion", "title", "createdAt",
            "lessonCount", "lessons", "packSha256", "aggregateSha256",
        )
        private val MANIFEST_LESSON_KEYS = setOf("lessonKey", "number", "file", "sha256")
    }
}
