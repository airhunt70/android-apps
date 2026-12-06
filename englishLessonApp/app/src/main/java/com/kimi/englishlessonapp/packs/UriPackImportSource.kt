package com.kimi.englishlessonapp.packs

import android.content.ContentResolver
import android.net.Uri
import com.kimi.englishlessonapp.backup.SafIo

/** [PackImportSource] backed by a SAF `OpenDocument` result. */
class UriPackImportSource(
    private val resolver: ContentResolver,
    private val uri: Uri,
    private val maxBytes: Int = PlpackValidator.DEFAULT_MAX_BYTES,
) : PackImportSource {
    override val fileName: String? = SafIo.displayName(resolver, uri)

    override suspend fun read(): ByteArray = SafIo.readBytes(resolver, uri, maxBytes)
}
