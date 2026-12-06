package com.kimi.englishlessonapp.packs

/**
 * Semantic version with **numeric** component comparison, so `1.10.0 > 1.9.0` (SPEC `.plpack`).
 * An optional pre-release/build suffix is accepted and ignored for ordering (Phase 1 packs use
 * plain `MAJOR.MINOR.PATCH`).
 */
data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        return patch.compareTo(other.patch)
    }

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val PATTERN = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)(?:[-+].*)?$")

        fun parseOrNull(value: String): SemVer? {
            val match = PATTERN.matchEntire(value.trim()) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].toIntOrNull() ?: return null
            if (major < 0 || minor < 0 || patch < 0) return null
            return SemVer(major, minor, patch)
        }

        fun parse(value: String): SemVer =
            parseOrNull(value) ?: throw PackValidationException("Invalid SemVer version '$value'")
    }
}
