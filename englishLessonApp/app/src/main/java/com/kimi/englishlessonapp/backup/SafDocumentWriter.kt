package com.kimi.englishlessonapp.backup

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.IOException

/** A SAF write could not be completed. The prior document is left untouched where the provider allows. */
class SafWriteException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Writes a completed document to a SAF `ACTION_CREATE_DOCUMENT` target (SPEC "Backup & portability").
 *
 * **Primary path = a single `CreateDocument` write**: [write] opens the target once and writes the
 * whole `ByteArray`. Because `ACTION_CREATE_DOCUMENT` creates a *new* document, an interrupted write
 * can never overwrite the previously exported file.
 *
 * `DocumentsContract.renameDocument` is optional and unsupported by many providers, so the
 * tmp-then-rename path ([writeTmpThenRename]) is attempted only where a parent document is known and
 * the provider returns a non-null rename result; callers that cannot supply that simply use [write].
 * The three `DocumentsContract` operations are injected ([createDocument], [renameDocument],
 * [deleteDocument]) so the whole path is unit-testable without a real provider.
 */
class SafDocumentWriter(
    private val resolver: ContentResolver,
    private val createDocument: (Uri, String, String) -> Uri? = { parent, mime, name ->
        DocumentsContract.createDocument(resolver, parent, mime, name)
    },
    private val renameDocument: (Uri, String) -> Uri? = { document, name ->
        DocumentsContract.renameDocument(resolver, document, name)
    },
    private val deleteDocument: (Uri) -> Unit = { document ->
        runCatching { DocumentsContract.deleteDocument(resolver, document) }
    },
) {

    fun write(target: Uri, bytes: ByteArray) {
        try {
            val stream = resolver.openOutputStream(target, "wt")
                ?: throw SafWriteException("the provider did not open a write stream for $target")
            stream.use { output ->
                output.write(bytes)
                output.flush()
            }
        } catch (e: SafWriteException) {
            throw e
        } catch (e: IOException) {
            throw SafWriteException("could not save the document: ${e.message}", e)
        }
    }

    /**
     * Writes [bytes] to a sibling temporary document, then renames it onto [displayName]. Returns the
     * final `Uri`, or `null` when the provider does not support document creation/rename — the caller
     * then falls back to [write] on the already-created target.
     *
     * The provider's rename contracts are not atomic: [renameDocument] replaces an existing
     * same-named sibling on most providers, and a failure deletes the temp document so no partial
     * `.tmp` file is left behind.
     */
    fun writeTmpThenRename(
        parent: Uri,
        displayName: String,
        mimeType: String,
        bytes: ByteArray,
    ): Uri? {
        val temp = createDocument(parent, mimeType, "$displayName.tmp")
            ?: return null
        return try {
            write(temp, bytes)
            val renamed = renameDocument(temp, displayName)
            if (renamed == null) deleteDocument(temp)
            renamed
        } catch (e: Exception) {
            deleteDocument(temp)
            throw e
        }
    }
}
