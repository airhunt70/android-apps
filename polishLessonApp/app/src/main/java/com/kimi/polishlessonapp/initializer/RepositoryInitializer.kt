package com.kimi.polishlessonapp.initializer

import android.content.res.AssetManager
import com.kimi.polishlessonapp.data.local.content.ContentDao
import com.kimi.polishlessonapp.packs.InstallOutcome
import com.kimi.polishlessonapp.packs.PackInstaller
import com.kimi.polishlessonapp.packs.PlpackValidator
import com.kimi.polishlessonapp.packs.SemVer

/**
 * First-run install of the bundled packs (core + the A2→B1 add-on shipped in assets). This is the
 * **only** install path for assets — there is deliberately no Room `onCreate` install hook (SPEC
 * locked decision #3). A pack installs when no `Pack` row exists for its `packId`, or when the
 * bundled `packVersion` is **higher** than the installed one (SemVer compare). Failures are surfaced
 * non-fatally by the caller. Later add-on packs are still imported by the user over USB/SAF.
 */
class RepositoryInitializer(
    private val readBundled: (String) -> ByteArray,
    private val installer: PackInstaller,
    private val contentDao: ContentDao,
    private val validator: PlpackValidator = PlpackValidator(),
) {
    /**
     * Installs/updates every bundled pack whose version is absent or newer.
     * @return the install outcomes; empty when all bundled packs are already current.
     */
    suspend fun ensureBundledPacks(
        paths: List<String> = BUNDLED_ASSET_PATHS,
    ): List<InstallOutcome> {
        val outcomes = mutableListOf<InstallOutcome>()
        for (path in paths) {
            ensureBundledPack(path)?.let { outcomes += it }
        }
        return outcomes
    }

    /** Single-pack entry point for the bundled core pack. */
    suspend fun ensureCorePack(): InstallOutcome? = ensureBundledPack(DEFAULT_ASSET_PATH)

    private suspend fun ensureBundledPack(path: String): InstallOutcome? {
        val bytes = readBundled(path)
        val validated = validator.validate(bytes, isBundled = true)

        val installed = contentDao.getPack(validated.manifest.packId)
        if (installed != null) {
            val installedVersion = SemVer.parseOrNull(installed.packVersion)
            if (installedVersion != null && validated.manifest.packVersion <= installedVersion) {
                return null
            }
        }
        return installer.installValidated(validated)
    }

    companion object {
        const val DEFAULT_ASSET_PATH = "packs/core.plpack"
        const val ADDON_ASSET_PATH = "packs/a2b1.plpack"
        val BUNDLED_ASSET_PATHS = listOf(DEFAULT_ASSET_PATH, ADDON_ASSET_PATH)

        fun fromAssets(
            assetManager: AssetManager,
            installer: PackInstaller,
            contentDao: ContentDao,
            validator: PlpackValidator = PlpackValidator(),
        ): RepositoryInitializer = RepositoryInitializer(
            readBundled = { path -> assetManager.open(path).use { it.readBytes() } },
            installer = installer,
            contentDao = contentDao,
            validator = validator,
        )
    }
}
