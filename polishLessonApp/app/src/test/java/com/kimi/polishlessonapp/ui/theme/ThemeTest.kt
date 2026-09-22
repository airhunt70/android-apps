package com.kimi.polishlessonapp.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ThemeTest {

    @Test
    fun lightSchemeIsTheStaticTealSeed() {
        val scheme = lessonColorScheme(darkTheme = false)
        assertEquals(Teal, scheme.primary)
        assertEquals(Paper, scheme.background)
        assertEquals(Paper, scheme.surface)
        assertEquals(Ink, scheme.onSurface)
    }

    @Test
    fun darkSchemeIsDesignedSeparately() {
        val scheme = lessonColorScheme(darkTheme = true)
        assertEquals(TealNight, scheme.primary)
        assertEquals(Night, scheme.background)
        assertEquals(InkNight, scheme.onSurface)
    }

    @Test
    fun lightAndDarkAreDistinct() {
        val light = lessonColorScheme(false)
        val dark = lessonColorScheme(true)
        assertNotEquals(light.primary, dark.primary)
        assertNotEquals(light.background, dark.background)
    }

    @Test
    fun schemesAreFixedConstantsNotGeneratedPerCall() {
        // Dynamic color would produce a wallpaper-dependent scheme; a static theme returns the same
        // instance every time regardless of the device.
        assertSame(LessonLightColors, lessonColorScheme(false))
        assertSame(LessonDarkColors, lessonColorScheme(true))
    }

    @Test
    fun textPairingsMeetWcagContrast() {
        fun luminance(c: Color): Double {
            fun channel(v: Float): Double {
                val s = v.toDouble()
                return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
        }

        fun contrast(a: Color, b: Color): Double {
            val la = luminance(a)
            val lb = luminance(b)
            val lighter = maxOf(la, lb)
            val darker = minOf(la, lb)
            return (lighter + 0.05) / (darker + 0.05)
        }

        val schemes = listOf(LessonLightColors, LessonDarkColors)
        schemes.forEach { scheme ->
            assertEquals(true, contrast(scheme.onPrimary, scheme.primary) >= 4.5)
            assertEquals(true, contrast(scheme.onPrimaryContainer, scheme.primaryContainer) >= 4.5)
            assertEquals(true, contrast(scheme.onSecondary, scheme.secondary) >= 4.5)
            assertEquals(true, contrast(scheme.onSecondaryContainer, scheme.secondaryContainer) >= 4.5)
            assertEquals(true, contrast(scheme.onSurface, scheme.surface) >= 4.5)
            assertEquals(true, contrast(scheme.onSurfaceVariant, scheme.surfaceVariant) >= 4.5)
            assertEquals(true, contrast(scheme.onError, scheme.error) >= 4.5)
            assertEquals(true, contrast(scheme.onErrorContainer, scheme.errorContainer) >= 4.5)
        }
        // Grade buttons are white-on-fill in both themes and must stay legible on *both* surfaces.
        val grades = listOf(GradeAgain, GradeHard, GradeGood, GradeEasy)
        grades.forEach { grade ->
            assertEquals(true, contrast(grade, Color.White) >= 4.5)
            assertEquals(true, contrast(grade, LessonLightColors.surface) >= 3.0)
            assertEquals(true, contrast(grade, LessonDarkColors.surface) >= 3.0)
        }
    }
}
