package com.kimi.englishlessonapp.packs

/** One central-directory record. [unixMode] is null when the archive was not made on a Unix host. */
data class ZipDirEntry(
    val name: String,
    val unixMode: Int?,
    val isDirectory: Boolean,
) {
    val isSymlink: Boolean get() = unixMode != null && (unixMode and FILE_TYPE_MASK) == FILE_TYPE_SYMLINK

    private companion object {
        const val FILE_TYPE_MASK = 0xF000
        const val FILE_TYPE_SYMLINK = 0xA000
    }
}

/**
 * Zip path-safety checks. The importer reads an allow-list only and never extracts to a path
 * derived from an archive entry, but it still **fails closed** on absolute paths, `..` segments,
 * backslashes, NUL, and Unix symlink entries (SPEC `.plpack`).
 *
 * Symlink detection needs the central directory's external file attributes, which `java.util.zip`
 * does not expose; this dependency-free reader parses them directly.
 */
object ZipSafety {
    private const val EOCD_SIGNATURE = 0x06054b50L
    private const val CENTRAL_SIGNATURE = 0x02014b50L
    private const val ZIP64_SENTINEL_16 = 0xFFFF
    private const val UNIX_HOST = 3
    private const val OSX_HOST = 19

    fun entries(zip: ByteArray): List<ZipDirEntry> {
        val eocd = findEndOfCentralDirectory(zip)
            ?: throw PackValidationException("not a zip archive: end-of-central-directory not found")
        val declaredCount = u16(zip, eocd + 10)
        val cdOffset = u32(zip, eocd + 16)
        if (declaredCount == ZIP64_SENTINEL_16 || cdOffset >= 0xFFFFFFFFL) {
            throw PackValidationException("zip64 archives are not supported")
        }
        if (cdOffset < 0 || cdOffset > zip.size) {
            throw PackValidationException("corrupt zip: central directory offset out of range")
        }

        // The EOCD count is attacker-controlled, so never trust it to bound the walk. Enumerate
        // central-directory records until the signature no longer matches, then require the
        // walked count to equal the declared count. A mismatch (e.g. a count patched to 0 while
        // real records remain) rejects the pack, fail closed.
        val result = ArrayList<ZipDirEntry>(declaredCount)
        var pointer = cdOffset.toInt()
        while (pointer + 46 <= zip.size && u32(zip, pointer) == CENTRAL_SIGNATURE) {
            val versionMadeBy = u16(zip, pointer + 4)
            val host = (versionMadeBy ushr 8) and 0xFF
            val nameLength = u16(zip, pointer + 28)
            val extraLength = u16(zip, pointer + 30)
            val commentLength = u16(zip, pointer + 32)
            val externalAttributes = u32(zip, pointer + 38)
            if (pointer + 46 + nameLength > zip.size) {
                throw PackValidationException("corrupt zip: truncated central directory name")
            }
            val name = String(zip, pointer + 46, nameLength, Charsets.UTF_8)
            val unixMode = if (host == UNIX_HOST || host == OSX_HOST) {
                ((externalAttributes ushr 16) and 0xFFFF).toInt()
            } else {
                null
            }
            result += ZipDirEntry(name = name, unixMode = unixMode, isDirectory = name.endsWith("/"))
            pointer += 46 + nameLength + extraLength + commentLength
        }
        if (result.size != declaredCount) {
            throw PackValidationException(
                "corrupt zip: central directory has ${result.size} record(s), " +
                    "EOCD declares $declaredCount",
            )
        }
        return result
    }

    fun isSafeName(name: String): Boolean {
        if (name.isEmpty()) return false
        if (name.startsWith("/")) return false
        if (name.contains('\\')) return false
        if (name.contains('\u0000')) return false
        if (Regex("^[A-Za-z]:").containsMatchIn(name)) return false
        return name.split('/').none { it == ".." }
    }

    /** Exposed for testing: a Unix-host entry is a symlink when its file-type bits are `S_IFLNK`. */
    fun isUnixSymlink(externalAttributes: Int, hostSystem: Int): Boolean {
        if (hostSystem != UNIX_HOST && hostSystem != OSX_HOST) return false
        val mode = (externalAttributes ushr 16) and 0xFFFF
        return (mode and 0xF000) == 0xA000
    }

    private fun findEndOfCentralDirectory(zip: ByteArray): Int? {
        if (zip.size < 22) return null
        val min = maxOf(0, zip.size - 22 - 0xFFFF)
        for (index in zip.size - 22 downTo min) {
            if (u32(zip, index) == EOCD_SIGNATURE) return index
        }
        return null
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun u32(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFF) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFF) shl 24)
}
