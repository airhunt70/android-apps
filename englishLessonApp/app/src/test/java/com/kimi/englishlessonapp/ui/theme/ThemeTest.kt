package com.kimi.englishlessonapp.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ThemeTest {

    @Test
    fun lightSchemeIsTheStaticBlueSeed() {
        val scheme = lessonColorScheme(darkTheme = false)
        assertEquals(Blue, scheme.primary)
        assertEquals(Paper, scheme.background)
        assertEquals(Paper, scheme.surface)
        assertEquals(Ink, scheme.onSurface)
    }

    @Test
    fun darkSchemeIsDesignedSeparately() {
        val scheme = lessonColorScheme(darkTheme = true)
        assertEquals(BlueNight, scheme.primary)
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

    @Test
    fun blockAccentsMeetNonTextContrast() {
        assertEquals(setOf(4, 5, 6, 7, 8), BlockAccentColors.keys)
        BlockAccentColors.forEach { (block, accent) ->
            assertEquals(
                "block $block accent must be visible on the light surface",
                true,
                contrast(accent, LessonLightColors.surface) >= 3.0,
            )
            assertEquals(
                "block $block accent must be visible on the dark surface",
                true,
                contrast(accent, LessonDarkColors.surface) >= 3.0,
            )
        }
    }

    @Test
    fun pastelBlockSurfacesKeepTextLegibleInBothThemes() {
        assertEquals(setOf(4, 5, 6, 7, 8), BlockSurfaceLight.keys)
        assertEquals(setOf(4, 5, 6, 7, 8), BlockSurfaceDark.keys)
        assertEquals(setOf(4, 5, 6, 7, 8), OnBlockSurfaceLight.keys)
        assertEquals(setOf(4, 5, 6, 7, 8), OnBlockSurfaceDark.keys)
        BlockSurfaceLight.forEach { (block, surface) ->
            assertEquals(
                "block $block light pastel must keep its text >= 4.5:1",
                true,
                contrast(OnBlockSurfaceLight.getValue(block), surface) >= 4.5,
            )
        }
        BlockSurfaceDark.forEach { (block, surface) ->
            assertEquals(
                "block $block dark pastel must keep its text >= 4.5:1",
                true,
                contrast(OnBlockSurfaceDark.getValue(block), surface) >= 4.5,
            )
        }
    }

    @Test
    fun readerCardSurfacesKeepTextAndAccentLegible() {
        // surfaceVariant is still the neutral app surface (used by the bottom-bar surfaces), and the
        // section header accent dot is the theme primary. Both pairings must stay >= 4.5:1 (text)
        // and >= 3:1 (dot) in BOTH themes. The reader's per-section pastel cards are asserted in
        // readerSectionPastelsKeepTextLegibleInBothThemes below.
        val schemes = listOf(LessonLightColors, LessonDarkColors)
        schemes.forEach { scheme ->
            assertEquals(true, contrast(scheme.onSurface, scheme.surfaceVariant) >= 4.5)
            assertEquals(true, contrast(scheme.primary, scheme.surfaceVariant) >= 3.0)
        }
    }

    @Test
    fun readerSectionPastelsKeepTextLegibleInBothThemes() {
        val expected = setOf(
            ReaderSection.TEACHER_NOTES,
            ReaderSection.NEW_WORDS,
            ReaderSection.WARM_UP,
            ReaderSection.STORY,
            ReaderSection.CIRCLE,
            ReaderSection.TALK,
            ReaderSection.GRAMMAR,
            ReaderSection.PRACTICE,
            ReaderSection.SPEAK,
            ReaderSection.CLOSE,
        )
        assertEquals(expected, SectionSurfaceLight.keys)
        assertEquals(expected, SectionSurfaceDark.keys)
        assertEquals(expected, OnSectionSurfaceLight.keys)
        assertEquals(expected, OnSectionSurfaceDark.keys)
        SectionSurfaceLight.forEach { (section, surface) ->
            assertEquals(
                "section $section light pastel must keep its text >= 4.5:1",
                true,
                contrast(OnSectionSurfaceLight.getValue(section), surface) >= 4.5,
            )
        }
        SectionSurfaceDark.forEach { (section, surface) ->
            assertEquals(
                "section $section dark pastel must keep its text >= 4.5:1",
                true,
                contrast(OnSectionSurfaceDark.getValue(section), surface) >= 4.5,
            )
        }
    }

    @Test
    fun talkSpeakerTintsKeepTextLegibleInBothThemes() {
        val expected = setOf(LEARNER_SPEAKER, TEACHER_SPEAKER)
        assertEquals(expected, SpeakerSurfaceLight.keys)
        assertEquals(expected, SpeakerSurfaceDark.keys)
        assertEquals(expected, OnSpeakerSurfaceLight.keys)
        assertEquals(expected, OnSpeakerSurfaceDark.keys)
        SpeakerSurfaceLight.forEach { (speaker, surface) ->
            assertEquals(
                "speaker $speaker light tint must keep its text >= 4.5:1",
                true,
                contrast(OnSpeakerSurfaceLight.getValue(speaker), surface) >= 4.5,
            )
        }
        SpeakerSurfaceDark.forEach { (speaker, surface) ->
            assertEquals(
                "speaker $speaker dark tint must keep its text >= 4.5:1",
                true,
                contrast(OnSpeakerSurfaceDark.getValue(speaker), surface) >= 4.5,
            )
        }
    }

    @Test
    fun sectionAccentDotsStayVisibleOnTheirOwnSurfaceInBothThemes() {
        // The reader's section header keeps a primary accent dot on the pastel card. Light primary
        // on the light pastel and the lifted dark primary on the dark pastel must both clear 3:1.
        SectionSurfaceLight.forEach { (section, surface) ->
            assertEquals(
                "section $section light dot must clear 3:1 on its pastel",
                true,
                contrast(LessonLightColors.primary, surface) >= 3.0,
            )
        }
        SectionSurfaceDark.forEach { (section, surface) ->
            assertEquals(
                "section $section dark dot must clear 3:1 on its pastel",
                true,
                contrast(LessonDarkColors.primary, surface) >= 3.0,
            )
        }
    }

    @Test
    fun blockAccentBarsStayVisibleOnTheirOwnSurfaceInBothThemes() {
        // The 4dp edge bar is an accent, but it must still read as one — >= 3:1 (non-text/border)
        // against the pastel card it sits on, in BOTH themes. Light accents on the light pastel and
        // the lifted dark accents on the dark pastel.
        assertEquals(setOf(4, 5, 6, 7, 8), BlockAccentColors.keys)
        assertEquals(setOf(4, 5, 6, 7, 8), BlockAccentDark.keys)
        BlockAccentColors.forEach { (block, accent) ->
            assertEquals(
                "block $block light accent bar must clear 3:1 on its light pastel",
                true,
                contrast(accent, BlockSurfaceLight.getValue(block)) >= 3.0,
            )
        }
        BlockAccentDark.forEach { (block, accent) ->
            assertEquals(
                "block $block dark accent bar must clear 3:1 on its dark pastel",
                true,
                contrast(accent, BlockSurfaceDark.getValue(block)) >= 3.0,
            )
        }
    }
}

private fun luminance(c: Color): Double {
    fun channel(v: Float): Double {
        val s = v.toDouble()
        return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
}

private fun contrast(a: Color, b: Color): Double {
    val la = luminance(a)
    val lb = luminance(b)
    val lighter = maxOf(la, lb)
    val darker = minOf(la, lb)
    return (lighter + 0.05) / (darker + 0.05)
}
