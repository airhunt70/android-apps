package com.kimi.englishlessonapp.tts

import java.io.File

/**
 * On-disk cache of pre-synthesized clips.
 *
 * **Cache location (SPEC "TTS cache location"):** `cacheDir/tts/` is the preferred primary
 * location, but the synthetic file must be readable by the **TTS engine process**. When the primary
 * location is not usable (ROM/SELinux), [writeCandidates] offers `getExternalFilesDir(...)` next so
 * the controller can synthesize into the engine-readable location; if neither works the controller
 * falls back to live synthesis. Files are disposable and pruned LRU-by-size.
 */
class TtsCacheStore(
    private val primaryDir: File,
    private val externalDir: File? = null,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
) {
    /** Directories to attempt synthesis into, best first; empty means "live synthesis only". */
    fun writeCandidates(): List<File> =
        searchDirs().filter { ensureDir(it) }

    /** Original directory order, whether or not it currently exists. */
    fun searchDirs(): List<File> = listOfNotNull(primaryDir, externalDir).distinct()

    fun fileIn(dir: File, fileName: String): File = File(dir, fileName)

    /** An existing, non-empty cached clip, searched primary-first. */
    fun find(fileName: String): File? =
        searchDirs().asSequence()
            .map { File(it, fileName) }
            .firstOrNull { it.isFile && it.length() > 0L }

    fun delete(fileName: String) {
        searchDirs().forEach { File(it, fileName).delete() }
    }

    /** Bounded LRU-by-size: delete least-recently-modified clips until the total fits. */
    fun prune() {
        val files = searchDirs().flatMap { dir ->
            dir.listFiles()?.filter { it.isFile } ?: emptyList()
        }
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes) break
            total -= file.length()
            file.delete()
        }
    }

    private fun ensureDir(dir: File): Boolean = dir.isDirectory || dir.mkdirs()

    companion object {
        /** 50 MiB of clips; comfortably above a lesson's worth of sentences. */
        const val DEFAULT_MAX_BYTES: Long = 50L * 1024L * 1024L
    }
}
