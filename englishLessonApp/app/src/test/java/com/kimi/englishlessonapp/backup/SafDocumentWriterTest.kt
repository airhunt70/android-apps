package com.kimi.englishlessonapp.backup

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows

@RunWith(AndroidJUnit4::class)
class SafDocumentWriterTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val resolver = context.contentResolver
    private val uri: Uri = Uri.parse("content://test/document")
    private val parent: Uri = Uri.parse("content://test/tree")

    @Test
    fun writesTheWholeDocumentInASingleStream() {
        val output = ByteArrayOutputStream()
        Shadows.shadowOf(resolver).registerOutputStream(uri, output)
        val bytes = "progress: żółć".toByteArray(Charsets.UTF_8)

        SafDocumentWriter(resolver).write(uri, bytes)

        assertArrayEquals(bytes, output.toByteArray())
    }

    @Test
    fun aFailedWriteIsSurfacedAsSafWriteException() {
        Shadows.shadowOf(resolver).registerOutputStream(
            uri,
            object : OutputStream() {
                override fun write(b: Int) = throw IOException("disk full")
            },
        )

        assertThrows(SafWriteException::class.java) {
            SafDocumentWriter(resolver).write(uri, byteArrayOf(1, 2, 3))
        }
    }

    @Test
    fun tmpThenRenameWritesTheTempDocumentAndReturnsTheRenamedUri() {
        val tempUri = Uri.parse("content://test/document.tmp")
        val renamedUri = Uri.parse("content://test/document")
        val output = ByteArrayOutputStream()
        Shadows.shadowOf(resolver).registerOutputStream(tempUri, output)
        var renamedFrom: Uri? = null
        var deleted: Uri? = null
        val bytes = "progress: żółć".toByteArray(Charsets.UTF_8)

        val result = SafDocumentWriter(
            resolver = resolver,
            createDocument = { _, _, name -> if (name.endsWith(".tmp")) tempUri else null },
            renameDocument = { document, _ ->
                renamedFrom = document
                renamedUri
            },
            deleteDocument = { deleted = it },
        ).writeTmpThenRename(parent, "progress.json", "application/json", bytes)

        assertEquals(renamedUri, result)
        assertEquals(tempUri, renamedFrom)
        assertNull(deleted)
        assertArrayEquals(bytes, output.toByteArray())
    }

    @Test
    fun tmpThenRenameFallsBackToNullWhenTheProviderCannotCreateDocuments() {
        val result = SafDocumentWriter(
            resolver = resolver,
            createDocument = { _, _, _ -> null },
        ).writeTmpThenRename(parent, "progress.json", "application/json", byteArrayOf(1))

        assertNull(result)
    }

    @Test
    fun tmpThenRenameDeletesTheTempDocumentWhenRenameIsUnsupported() {
        val tempUri = Uri.parse("content://test/document.tmp")
        Shadows.shadowOf(resolver).registerOutputStream(tempUri, ByteArrayOutputStream())
        var deleted: Uri? = null

        val result = SafDocumentWriter(
            resolver = resolver,
            createDocument = { _, _, _ -> tempUri },
            renameDocument = { _, _ -> null },
            deleteDocument = { deleted = it },
        ).writeTmpThenRename(parent, "progress.json", "application/json", byteArrayOf(1))

        assertNull(result)
        assertEquals(tempUri, deleted)
    }

    @Test
    fun tmpThenRenameDeletesTheTempDocumentWhenTheWriteFails() {
        val tempUri = Uri.parse("content://test/document.tmp")
        Shadows.shadowOf(resolver).registerOutputStream(
            tempUri,
            object : OutputStream() {
                override fun write(b: Int) = throw IOException("disk full")
            },
        )
        var deleted: Uri? = null

        assertThrows(SafWriteException::class.java) {
            SafDocumentWriter(
                resolver = resolver,
                createDocument = { _, _, _ -> tempUri },
                renameDocument = { _, _ -> Uri.parse("content://test/document") },
                deleteDocument = { deleted = it },
            ).writeTmpThenRename(parent, "progress.json", "application/json", byteArrayOf(1))
        }
        assertEquals(tempUri, deleted)
    }
}
