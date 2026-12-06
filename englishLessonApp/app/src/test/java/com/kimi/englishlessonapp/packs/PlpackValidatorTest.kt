package com.kimi.englishlessonapp.packs

import com.kimi.englishlessonapp.support.LessonFixture
import com.kimi.englishlessonapp.support.PackBuilder
import org.junit.Assert.assertEquals
import org.junit.Test

class PlpackValidatorTest {
    private val validator = PlpackValidator()

    private fun addon() = PackBuilder(packId = "addon")

    @Test
    fun acceptsAValidImportedPack() {
        val pack = validator.validate(addon().lesson("lsn1", 1).build(), isBundled = false)
        assertEquals("addon", pack.manifest.packId)
        assertEquals(SemVer(1, 0, 0), pack.manifest.packVersion)
        assertEquals(1, pack.lessons.size)
    }

    @Test
    fun acceptsTheBundledCorePack() {
        val pack = validator.validate(PackBuilder().lesson("lsn1", 1).build(), isBundled = true)
        assertEquals("core", pack.manifest.packId)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsImportedPackClaimingCore() {
        validator.validate(PackBuilder().lesson("lsn1", 1).build(), isBundled = false)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsAbsolutePathEntry() {
        validator.validate(addon().extra("/evil.json", byteArrayOf(1)).build(), false)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsParentTraversalEntry() {
        validator.validate(addon().extra("../evil.json", byteArrayOf(1)).build(), false)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsBackslashEntry() {
        validator.validate(addon().extra("lessons\\evil.json", byteArrayOf(1)).build(), false)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsEntryOutsideTheAllowList() {
        validator.validate(addon().lesson("lsn1", 1).extra("other.txt", byteArrayOf(1)).build(), false)
    }

    @Test
    fun allowsTheReservedAudioDirectory() {
        val pack = validator.validate(
            addon().lesson("lsn1", 1).extra("audio/clip.mp3", byteArrayOf(1, 2, 3)).build(),
            false,
        )
        assertEquals(1, pack.lessons.size)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsUnknownSchemaVersion() {
        validator.validate(PackBuilder(packId = "addon", schemaVersion = 2).lesson("lsn1", 1).build(), false)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsNewerMinAppSchemaVersion() {
        validator.validate(
            PackBuilder(packId = "addon", minAppSchemaVersion = 2).lesson("lsn1", 1).build(),
            false,
        )
    }

    @Test(expected = PackValidationException::class)
    fun rejectsSha256Mismatch() {
        validator.validate(addon().lesson("lsn1", 1).withWrongSha().build(), false)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsDuplicateLessonNumberWithinPack() {
        validator.validate(
            addon().lesson("lsn1", 1).lesson("lsn2", 1).build(),
            false,
        )
    }

    @Test(expected = PackValidationException::class)
    fun rejectsAnEmptyPack() {
        validator.validate(addon().build(), false)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsMalformedLessonJson() {
        validator.validate(addon().lesson("lsn1", 1, "{\"bad\":true}").build(), false)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsAMissingManifest() {
        validator.validate(addon().lesson("lsn1", 1).omitManifest().build(), false)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsLessonKeyMismatch() {
        validator.validate(
            addon().lesson("lsn1", 1, LessonFixture.json("lsn2", 1)).build(),
            false,
        )
    }

    @Test(expected = PackValidationException::class)
    fun rejectsAnUnlistedLessonFile() {
        validator.validate(
            addon().lesson("lsn1", 1)
                .extra("lessons/other.json", LessonFixture.json("other", 9).toByteArray())
                .build(),
            false,
        )
    }

    @Test(expected = PackValidationException::class)
    fun rejectsADisallowedPackId() {
        validator.validate(PackBuilder(packId = "Bad Id").lesson("lsn1", 1).build(), false)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsAPackWithUnderReportedEocdEntryCount() {
        val zip = addon().lesson("lsn1", 1).extra("other.txt", byteArrayOf(1)).build()
        validator.validate(patchEocdEntryCount(zip, 0), false)
    }

    @Test(expected = PackValidationException::class)
    fun rejectsWhenExtractionEntriesDoNotMatchTheCentralDirectory() {
        val zip = addon().lesson("lsn1", 1).build()
        validator.validate(renameFirstCentralDirectoryEntry(zip, "audio/aa.json"), false)
    }

    private fun patchEocdEntryCount(zip: ByteArray, count: Int): ByteArray {
        val patched = zip.copyOf()
        val eocd = findEndOfCentralDirectory(patched)
        patched[eocd + 10] = (count and 0xFF).toByte()
        patched[eocd + 11] = ((count ushr 8) and 0xFF).toByte()
        return patched
    }

    private fun renameFirstCentralDirectoryEntry(zip: ByteArray, newName: String): ByteArray {
        val patched = zip.copyOf()
        val offset = firstCentralDirectoryOffset(patched)
        val nameLength = u16(patched, offset + 28)
        val newBytes = newName.toByteArray(Charsets.UTF_8)
        require(newBytes.size == nameLength) {
            "replacement name must be $nameLength bytes, was ${newBytes.size}"
        }
        System.arraycopy(newBytes, 0, patched, offset + 46, newBytes.size)
        return patched
    }

    private fun findEndOfCentralDirectory(bytes: ByteArray): Int {
        for (index in bytes.size - 22 downTo 0) {
            if (u32(bytes, index) == 0x06054b50L) return index
        }
        throw IllegalStateException("end of central directory not found")
    }

    private fun firstCentralDirectoryOffset(bytes: ByteArray): Int {
        for (index in 0..bytes.size - 4) {
            if (u32(bytes, index) == 0x02014b50L) return index
        }
        throw IllegalStateException("central directory not found")
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun u32(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFF) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFF) shl 24)
}
