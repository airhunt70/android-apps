package com.kimi.englishlessonapp.packs

import com.kimi.englishlessonapp.support.PackBuilder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ZipSafetyTest {
    @Test
    fun rejectsUnsafeNames() {
        assertFalse(ZipSafety.isSafeName(""))
        assertFalse(ZipSafety.isSafeName("/absolute"))
        assertFalse(ZipSafety.isSafeName("../evil"))
        assertFalse(ZipSafety.isSafeName("lessons/../evil"))
        assertFalse(ZipSafety.isSafeName("a\\b"))
        assertFalse(ZipSafety.isSafeName("C:\\evil"))
        assertFalse(ZipSafety.isSafeName("nul\u0000name"))
    }

    @Test
    fun acceptsAllowListedNames() {
        assertTrue(ZipSafety.isSafeName("manifest.json"))
        assertTrue(ZipSafety.isSafeName("lessons/lsn1.json"))
        assertTrue(ZipSafety.isSafeName("audio/clip.mp3"))
    }

    @Test
    fun detectsUnixSymlinkMode() {
        assertTrue(ZipSafety.isUnixSymlink(0xA1FF shl 16, hostSystem = 3))
        assertTrue(ZipSafety.isUnixSymlink(0xA1FF shl 16, hostSystem = 19))
        assertFalse(ZipSafety.isUnixSymlink(0x81A4 shl 16, hostSystem = 3))
        assertFalse(ZipSafety.isUnixSymlink(0xA1FF shl 16, hostSystem = 0))
    }

    @Test
    fun readsEntriesFromARealZip() {
        val zip = PackBuilder(packId = "addon").lesson("lsn1", 1).build()
        val names = ZipSafety.entries(zip).map { it.name }
        assertTrue(names.contains("manifest.json"))
        assertTrue(names.contains("lessons/lsn1.json"))
    }

    @Test
    fun flagsASymlinkEntry() {
        val zip = makeSymlinkZip("evil.txt")
        val entry = ZipSafety.entries(zip).single { it.name == "evil.txt" }
        assertTrue(entry.isSymlink)
    }

    private fun makeSymlinkZip(name: String): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry(name))
            zip.write("x".toByteArray())
            zip.closeEntry()
        }
        val bytes = output.toByteArray()
        val index = findCentralDirectory(bytes)
        bytes[index + 5] = 3 // version-made-by high byte = Unix host
        writeLe32(bytes, index + 38, 0xA1FF shl 16) // S_IFLNK | 0o777
        return bytes
    }

    private fun findCentralDirectory(bytes: ByteArray): Int {
        for (index in 0 until bytes.size - 4) {
            if (bytes[index] == 0x50.toByte() && bytes[index + 1] == 0x4B.toByte() &&
                bytes[index + 2] == 0x01.toByte() && bytes[index + 3] == 0x02.toByte()
            ) {
                return index
            }
        }
        error("central directory not found")
    }

    private fun writeLe32(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xFF).toByte()
        bytes[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        bytes[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        bytes[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
