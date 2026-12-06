package com.kimi.englishlessonapp.packs

import com.kimi.englishlessonapp.backup.SafSizeCapException

/**
 * A chosen pack file the import coordinator can read without knowing about Android URIs. The SAF
 * adapter supplies a `ContentResolver`-backed implementation; tests use an in-memory one.
 */
interface PackImportSource {
    /** Display name of the chosen file, when the provider exposes one. */
    val fileName: String?

    suspend fun read(): ByteArray
}

/** UI-facing result of a pack import (SPEC `.plpack` outcomes + failure modes). */
sealed interface PackImportResult {
    data class Installed(
        val packId: String,
        val version: String,
        val lessonCount: Int,
        val cards: Int,
        val glosses: Int,
        val action: InstallAction,
    ) : PackImportResult

    data class Rejected(
        val code: PackFailureCode,
        val detail: String?,
    ) : PackImportResult
}

/**
 * Turns an arbitrary chosen file into a validated, installed pack, mapping every rejection to a
 * [PackFailureCode]. Validation is by **file extension and zip header**, never by MIME type
 * (SPEC "Backup & portability"): an imported pack must be a `.plpack`, and only the archive bytes
 * decide whether it is a zip.
 *
 * A **null [PackImportSource.fileName] bypasses only the extension check** (some providers expose no
 * display name); the mandatory zip-header check and the bounded read still apply, so a null-named
 * stream can neither be trusted by name nor read without a size cap.
 */
class PackImportCoordinator(private val installer: PackInstaller) {
    suspend fun import(source: PackImportSource): PackImportResult {
        val name = source.fileName
        if (name != null && !hasPlpackExtension(name)) {
            return PackImportResult.Rejected(PackFailureCode.WRONG_FILE_TYPE, name)
        }

        val bytes = try {
            source.read()
        } catch (e: SafSizeCapException) {
            return PackImportResult.Rejected(PackFailureCode.SIZE_CAP, e.message)
        } catch (e: Exception) {
            return PackImportResult.Rejected(PackFailureCode.READ_FAILED, e.message)
        }
        if (!hasZipHeader(bytes)) {
            return PackImportResult.Rejected(PackFailureCode.NOT_A_ZIP, name)
        }

        return try {
            when (val outcome = installer.install(bytes, isBundled = false)) {
                is InstallOutcome.Installed -> PackImportResult.Installed(
                    packId = outcome.packId,
                    version = outcome.version,
                    lessonCount = outcome.lessonCount,
                    cards = outcome.cards,
                    glosses = outcome.glosses,
                    action = outcome.action,
                )

                is InstallOutcome.Refused -> PackImportResult.Rejected(outcome.code, outcome.reason)
            }
        } catch (e: PackValidationException) {
            PackImportResult.Rejected(e.code, e.message)
        }
    }

    companion object {
        const val PLPACK_EXTENSION = ".plpack"

        fun hasPlpackExtension(name: String): Boolean {
            val leaf = name.substringAfterLast('/').substringAfterLast('\\')
            return leaf.endsWith(PLPACK_EXTENSION, ignoreCase = true)
        }

        /** Zip local-file header `PK\x03\x04`. */
        fun hasZipHeader(bytes: ByteArray): Boolean =
            bytes.size >= 4 &&
                bytes[0] == 0x50.toByte() &&
                bytes[1] == 0x4B.toByte() &&
                bytes[2] == 0x03.toByte() &&
                bytes[3] == 0x04.toByte()
    }
}
