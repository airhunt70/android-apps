package com.kimi.englishlessonapp.backup

import java.io.ByteArrayInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SafIoTest {

    @Test
    fun readsAFileJustOverTheCapAsASizeCapFailure() {
        val limit = 1024
        val bytes = ByteArray(limit + 1) { 7 }

        val error = assertThrows(SafSizeCapException::class.java) {
            SafIo.readBounded(ByteArrayInputStream(bytes), limit)
        }

        assertEquals(limit, error.maxBytes)
    }

    @Test
    fun readsAFileUnderTheCapSuccessfully() {
        val bytes = ByteArray(1024) { 7 }

        val result = SafIo.readBounded(ByteArrayInputStream(bytes), 4096)

        assertArrayEquals(bytes, result)
    }

    @Test
    fun readsAFileExactlyAtTheCapSuccessfully() {
        val bytes = ByteArray(4096) { 3 }

        assertArrayEquals(bytes, SafIo.readBounded(ByteArrayInputStream(bytes), 4096))
    }

    @Test
    fun aZeroCapRejectsAnyRead() {
        assertThrows(SafSizeCapException::class.java) {
            SafIo.readBounded(ByteArrayInputStream(byteArrayOf(1)), 0)
        }
    }
}
