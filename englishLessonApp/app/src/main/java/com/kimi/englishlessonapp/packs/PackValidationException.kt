package com.kimi.englishlessonapp.packs

/**
 * The whole pack is rejected atomically; this carries the reason and a machine-readable [code] the
 * import UI maps to specific, actionable copy.
 */
class PackValidationException(
    message: String,
    val code: PackFailureCode = PackFailureCode.OTHER,
) : Exception(message)
