package com.kimi.englishlessonapp.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Per-section pastel palette for the lesson READER (SPEC "Theme & type"). The lesson list already
// colors each block's row with the BlockSurface* pastels; this is a separate, finer layer: every
// reader section (Teacher notes, New words, Warm-up … Close) gets its own joyful pastel card so the
// long reader page stops reading as one grey slab. The block pastels key off the block number; these
// key off the section type, so a Warm-up and a Story can be told apart at a glance regardless of the
// block they belong to.
//
// Contrast rules mirror the block pastels: a designed light pastel carries dark text and a designed
// dark pastel (a separate saturated color, never an auto-inversion) carries light text, every pairing
// >= 4.5:1 in BOTH themes, asserted in ThemeTest. English reading text never sits on a saturated
// color — it sits on these pale pastels at the matching on-section color.

/** The ten reader sections, in reader order. Doubles as the color key for [SectionSurfaceLight]. */
enum class ReaderSection {
    TEACHER_NOTES,
    NEW_WORDS,
    WARM_UP,
    STORY,
    CIRCLE,
    TALK,
    GRAMMAR,
    PRACTICE,
    SPEAK,
    CLOSE,
}

// ---- Light: pale pastels + dark text (>= 4.5:1) ----

val SectionSurfaceLight: Map<ReaderSection, Color> = mapOf(
    ReaderSection.TEACHER_NOTES to Color(0xFFE7E6D2), // olive — neutral, teacher-facing
    ReaderSection.NEW_WORDS to Color(0xFFD3E4FA), // blue — new vocabulary
    ReaderSection.WARM_UP to Color(0xFFCBEDF6), // sky cyan — a gentle start
    ReaderSection.STORY to Color(0xFFD5EBD3), // green — the reading
    ReaderSection.CIRCLE to Color(0xFFF6E6A8), // yellow — a quick check
    ReaderSection.TALK to Color(0xFFE4DCF5), // lavender — dialogue
    ReaderSection.GRAMMAR to Color(0xFFF7DCD5), // coral — the one-job rule
    ReaderSection.PRACTICE to Color(0xFFCDEBE6), // turquoise — drills
    ReaderSection.SPEAK to Color(0xFFF7E0C0), // orange — say it aloud
    ReaderSection.CLOSE to Color(0xFFD9DFE8), // grey-blue — homework
)

val OnSectionSurfaceLight: Map<ReaderSection, Color> = mapOf(
    ReaderSection.TEACHER_NOTES to Color(0xFF3A3A1A),
    ReaderSection.NEW_WORDS to Color(0xFF0A2A52),
    ReaderSection.WARM_UP to Color(0xFF093A44),
    ReaderSection.STORY to Color(0xFF12331F),
    ReaderSection.CIRCLE to Color(0xFF4A3408),
    ReaderSection.TALK to Color(0xFF2E2350),
    ReaderSection.GRAMMAR to Color(0xFF4A1414),
    ReaderSection.PRACTICE to Color(0xFF0A3A35),
    ReaderSection.SPEAK to Color(0xFF4A2A08),
    ReaderSection.CLOSE to Color(0xFF1C2A3A),
)

// ---- Dark: designed saturated pastels + light text (>= 4.5:1) ----

val SectionSurfaceDark: Map<ReaderSection, Color> = mapOf(
    ReaderSection.TEACHER_NOTES to Color(0xFF3F3F28),
    ReaderSection.NEW_WORDS to Color(0xFF14325C),
    ReaderSection.WARM_UP to Color(0xFF123F4A),
    ReaderSection.STORY to Color(0xFF163B26),
    ReaderSection.CIRCLE to Color(0xFF4F4012),
    ReaderSection.TALK to Color(0xFF352A5E),
    ReaderSection.GRAMMAR to Color(0xFF53211D),
    ReaderSection.PRACTICE to Color(0xFF123A35),
    ReaderSection.SPEAK to Color(0xFF4F3010),
    ReaderSection.CLOSE to Color(0xFF2A333E),
)

val OnSectionSurfaceDark: Map<ReaderSection, Color> = mapOf(
    ReaderSection.TEACHER_NOTES to Color(0xFFE7E6C8),
    ReaderSection.NEW_WORDS to Color(0xFFD4E3FA),
    ReaderSection.WARM_UP to Color(0xFFCDEEF6),
    ReaderSection.STORY to Color(0xFFD5ECD5),
    ReaderSection.CIRCLE to Color(0xFFF6E8B8),
    ReaderSection.TALK to Color(0xFFE4DCF5),
    ReaderSection.GRAMMAR to Color(0xFFF7DCD5),
    ReaderSection.PRACTICE to Color(0xFFCDEBE6),
    ReaderSection.SPEAK to Color(0xFFF7E2C8),
    ReaderSection.CLOSE to Color(0xFFD9DFE8),
)

/**
 * The pastel background for a reader section's card, theme-aware (light pastel in light mode,
 * designed dark pastel in dark mode). An unmapped section falls back to the neutral surface.
 */
@Composable
fun sectionSurface(section: ReaderSection): Color =
    if (LocalDarkTheme.current) {
        SectionSurfaceDark[section] ?: MaterialTheme.colorScheme.surface
    } else {
        SectionSurfaceLight[section] ?: MaterialTheme.colorScheme.surface
    }

/**
 * The text color that stays legible on [sectionSurface] (dark text on the light pastel, light text
 * on the dark pastel — >= 4.5:1). An unmapped section falls back to the neutral onSurface.
 */
@Composable
fun onSectionSurface(section: ReaderSection): Color =
    if (LocalDarkTheme.current) {
        OnSectionSurfaceDark[section] ?: MaterialTheme.colorScheme.onSurface
    } else {
        OnSectionSurfaceLight[section] ?: MaterialTheme.colorScheme.onSurface
    }

// ---- Talk dialogue: a distinct pastel per speaker ----

// In the Talk section every line becomes a speaker-tinted row. The learner ("Ona") and the
// person leading the practice ("Ty") get distinct pastels; service roles (Sprzedawca, Kelner,
// Recepcjonista, ...) share a neutral tint. The speaker label is rendered explicitly. Contrast
// rules: dark text on the light tint and light text on the designed dark tint, >= 4.5:1.

const val LEARNER_SPEAKER = "Ona"
const val TEACHER_SPEAKER = "Ty"

val SpeakerSurfaceLight: Map<String, Color> = mapOf(
    LEARNER_SPEAKER to Color(0xFFF5D8E2), // pink — Ona
    TEACHER_SPEAKER to Color(0xFFD0E3FB), // blue — Ty
)

val OnSpeakerSurfaceLight: Map<String, Color> = mapOf(
    LEARNER_SPEAKER to Color(0xFF4A1428),
    TEACHER_SPEAKER to Color(0xFF0A2A52),
)

val SpeakerSurfaceDark: Map<String, Color> = mapOf(
    LEARNER_SPEAKER to Color(0xFF52202E),
    TEACHER_SPEAKER to Color(0xFF14325C),
)

val OnSpeakerSurfaceDark: Map<String, Color> = mapOf(
    LEARNER_SPEAKER to Color(0xFFF5D8E2),
    TEACHER_SPEAKER to Color(0xFFD4E3FA),
)

/** The theme-aware row background for a dialogue speaker. */
@Composable
fun speakerSurface(speaker: String): Color =
    if (LocalDarkTheme.current) {
        SpeakerSurfaceDark[speaker] ?: Color(0xFF2A2438)
    } else {
        SpeakerSurfaceLight[speaker] ?: Color(0xFFE6E1F0)
    }

/** The text color that stays legible on [speakerSurface] (>= 4.5:1). */
@Composable
fun onSpeakerSurface(speaker: String): Color =
    if (LocalDarkTheme.current) {
        OnSpeakerSurfaceDark[speaker] ?: Color(0xFFE6E1F0)
    } else {
        OnSpeakerSurfaceLight[speaker] ?: Color(0xFF2A2340)
    }
