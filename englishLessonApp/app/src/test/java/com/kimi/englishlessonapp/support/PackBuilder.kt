package com.kimi.englishlessonapp.support

import com.kimi.englishlessonapp.packs.Hashing
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Builds in-memory `.plpack` zips for tests. The manifest is generated with correct per-lesson
 * `sha256` values unless [wrongSha] is set, so tests can isolate one broken rule at a time.
 */
class PackBuilder(
    private val packId: String = "core",
    private val packVersion: String = "1.0.0",
    private val minAppSchemaVersion: Int = 1,
    private val schemaVersion: Int = 1,
) {
    private data class LessonEntry(val key: String, val number: Int, val bytes: ByteArray)

    private val lessonEntries = mutableListOf<LessonEntry>()
    private val extras = LinkedHashMap<String, ByteArray>()
    private var includeManifest = true
    private var wrongSha = false

    fun lesson(key: String, number: Int, json: String = LessonFixture.json(key, number)): PackBuilder {
        lessonEntries += LessonEntry(key, number, json.toByteArray(Charsets.UTF_8))
        return this
    }

    fun extra(name: String, bytes: ByteArray): PackBuilder {
        extras[name] = bytes
        return this
    }

    fun omitManifest(): PackBuilder {
        includeManifest = false
        return this
    }

    fun withWrongSha(): PackBuilder {
        wrongSha = true
        return this
    }

    fun build(): ByteArray {
        val manifest = manifestJson()
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            if (includeManifest) {
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(manifest.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            lessonEntries.forEach { entry ->
                zip.putNextEntry(ZipEntry("lessons/${entry.key}.json"))
                zip.write(entry.bytes)
                zip.closeEntry()
            }
            extras.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    fun buildWithEntry(name: String, bytes: ByteArray): ByteArray = extra(name, bytes).build()

    private fun manifestJson(): String {
        val entries = lessonEntries.map { entry ->
            val sha = if (wrongSha) "0".repeat(64) else Hashing.sha256Hex(entry.bytes)
            Triple(entry.key, entry.number, sha)
        }
        val aggregate = Hashing.sha256Hex(
            entries.joinToString(separator = "") { (key, _, sha) -> "$key:$sha\n" },
        )

        val builder = StringBuilder()
        builder.append("{")
        builder.append("\"schemaVersion\":").append(schemaVersion).append(",")
        builder.append("\"minAppSchemaVersion\":").append(minAppSchemaVersion).append(",")
        builder.append("\"packId\":\"").append(packId).append("\",")
        builder.append("\"packVersion\":\"").append(packVersion).append("\",")
        builder.append("\"title\":\"test pack\",")
        builder.append("\"createdAt\":\"2026-09-14T00:00:00Z\",")
        builder.append("\"lessonCount\":").append(lessonEntries.size).append(",")
        builder.append("\"lessons\":[")
        entries.forEachIndexed { index, (key, number, sha) ->
            if (index > 0) builder.append(",")
            builder.append("{")
            builder.append("\"lessonKey\":\"").append(key).append("\",")
            builder.append("\"number\":").append(number).append(",")
            builder.append("\"file\":\"lessons/").append(key).append(".json\",")
            builder.append("\"sha256\":\"").append(sha).append("\"")
            builder.append("}")
        }
        builder.append("],")
        builder.append("\"packSha256\":\"").append(aggregate).append("\"")
        builder.append("}")
        return builder.toString()
    }
}
