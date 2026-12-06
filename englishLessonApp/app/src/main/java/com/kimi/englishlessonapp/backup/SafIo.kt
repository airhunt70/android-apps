package com.kimi.englishlessonapp.backup

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * A chosen document exceeds the caller's [maxBytes] cap. Thrown by the bounded read **before** the
 * whole file is materialized, so an oversized/hostile file cannot OOM the app.
 */
class SafSizeCapException(val maxBytes: Int) :
    IOException("the file exceeds the ${maxBytes}-byte size cap")

/** Small `ContentResolver` helpers for SAF document pickers (display name, byte/text reads). */
object SafIo {
    /** Progress JSON is overlay-only and typically small; cap it well below the pack cap. */
    const val DEFAULT_PROGRESS_MAX_BYTES = 16 * 1024 * 1024

    /** The provider's display name for [uri], or null when it does not expose one. */
    fun displayName(resolver: ContentResolver, uri: Uri): String? =
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0 && !cursor.isNull(index)) cursor.getString(index) else null
                } else {
                    null
                }
            }
        }.getOrNull()

    /**
     * Streams [uri] into memory, aborting with [SafSizeCapException] as soon as more than [maxBytes]
     * has been read. Never allocates the full file when it is over the cap.
     */
    fun readBytes(resolver: ContentResolver, uri: Uri, maxBytes: Int): ByteArray =
        resolver.openInputStream(uri)?.use { readBounded(it, maxBytes) }
            ?: throw IOException("the provider did not open a read stream for $uri")

    fun readText(resolver: ContentResolver, uri: Uri, maxBytes: Int): String =
        readBytes(resolver, uri, maxBytes).toString(Charsets.UTF_8)

    internal fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        if (maxBytes <= 0) throw SafSizeCapException(maxBytes)
        val output = ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var total = 0L
        while (true) {
            val toRead = minOf(chunk.size.toLong(), (maxBytes + 1L) - total).toInt()
            if (toRead <= 0) throw SafSizeCapException(maxBytes)
            val read = input.read(chunk, 0, toRead)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw SafSizeCapException(maxBytes)
            output.write(chunk, 0, read)
        }
        return output.toByteArray()
    }
}
