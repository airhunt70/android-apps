package com.kimi.englishlessonapp.packs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerTest {
    @Test
    fun comparesNumericallyNotLexically() {
        val oneTen = SemVer.parse("1.10.0")
        val oneNine = SemVer.parse("1.9.0")
        assertTrue("1.10.0 must be greater than 1.9.0", oneTen > oneNine)
        assertTrue(oneNine < oneTen)
    }

    @Test
    fun equalVersionsCompareEqual() {
        assertEquals(SemVer.parse("2.3.4"), SemVer.parse("2.3.4"))
        assertEquals(0, SemVer.parse("2.3.4").compareTo(SemVer.parse("2.3.4")))
    }

    @Test
    fun ordersByMajorThenMinorThenPatch() {
        assertTrue(SemVer.parse("2.0.0") > SemVer.parse("1.99.99"))
        assertTrue(SemVer.parse("1.2.0") > SemVer.parse("1.1.9"))
        assertTrue(SemVer.parse("1.1.2") > SemVer.parse("1.1.1"))
    }

    @Test
    fun acceptsPreReleaseSuffixForOrdering() {
        assertEquals(SemVer(1, 0, 0), SemVer.parse("1.0.0-beta.1"))
    }

    @Test
    fun rejectsInvalidVersions() {
        assertNull(SemVer.parseOrNull("1.0"))
        assertNull(SemVer.parseOrNull("1.0.0.0"))
        assertNull(SemVer.parseOrNull("v1.0.0"))
        assertNull(SemVer.parseOrNull("abc"))
    }

    @Test(expected = PackValidationException::class)
    fun parseThrowsOnInvalid() {
        SemVer.parse("nope")
    }
}
