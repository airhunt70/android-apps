package com.kimi.englishlessonapp.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Per-block accent palette (SPEC "Theme & type"): five fixed hues, one per block 4–8 — the app has
// exactly five blocks (~13 lessons each). A hue is used ONLY as an accent: a thin edge bar on a
// lesson row and a small marker on the block header. It is never a card or background fill.
//
// Why accent, not a full tint? (1) Readability — a fully tinted card fights the neutral Paper/Night
// surfaces and dark mode, while a 4dp edge keeps text on the neutral surface where the WCAG text
// pairings are already guaranteed. (2) Hierarchy — five blocks vs ~100 lessons, so a per-block (not
// per-lesson) hue stays scannable and never turns into rainbow noise.
//
// Every hue meets WCAG >= 3:1 against both the light and dark surfaces (non-text/border threshold),
// asserted in ThemeTest.
//
// The pastel SURFACES (Color.kt: BlockSurfaceLight/Dark) are a separate layer: they tint a lesson
// row's card on the LIST only. Pastels stay off the reader — long-form English reading stays on the
// neutral surface where the base onSurface/onBackground pairings already guarantee 4.5:1. A pastel
// fill on the reader would fight the grade palette and the practice feedback colors.

/** Block -> accent hue, exposed so ThemeTest can assert the >= 3:1 surface contrast. */
val BlockAccentColors: Map<Int, Color> = mapOf(
    4 to Color(0xFF1E6FCB), // blue — the foundation
    5 to Color(0xFF1B6E5F), // green — growth
    6 to Color(0xFF9A5B00), // orange — attention
    7 to Color(0xFF6A4FB6), // purple — advanced
    8 to Color(0xFFB3325A), // pink-red — mastery
)

/**
 * The accent hue for a block, theme-aware. In dark mode the mid-tone light accent would fall below
 * 3:1 against the dark pastel card (1.66–1.99:1), so a luminance-lifted variant is used instead —
 * the 4dp edge bar stays a visible accent at night. Unknown blocks (a future pack block, or a null
 * block) fall back to the theme primary so an accent is always present — never a missing color.
 */
@Composable
fun blockAccent(block: Int?): Color =
    if (LocalDarkTheme.current) {
        BlockAccentDark[block] ?: MaterialTheme.colorScheme.primary
    } else {
        BlockAccentColors[block] ?: MaterialTheme.colorScheme.primary
    }

/**
 * The pastel background for a block's lesson-row card, theme-aware (light pastel in light mode,
 * designed dark pastel in dark mode — never an auto-inversion). Unknown blocks fall back to the
 * neutral [androidx.compose.material3.ColorScheme.surface].
 */
@Composable
fun blockSurface(block: Int): Color =
    if (LocalDarkTheme.current) {
        BlockSurfaceDark[block] ?: MaterialTheme.colorScheme.surface
    } else {
        BlockSurfaceLight[block] ?: MaterialTheme.colorScheme.surface
    }

/**
 * The text color that stays legible on [blockSurface] (dark text on the light pastel, light text on
 * the dark pastel — >= 4.5:1). Unknown blocks fall back to the neutral onSurface.
 */
@Composable
fun onBlockSurface(block: Int): Color =
    if (LocalDarkTheme.current) {
        OnBlockSurfaceDark[block] ?: MaterialTheme.colorScheme.onSurface
    } else {
        OnBlockSurfaceLight[block] ?: MaterialTheme.colorScheme.onSurface
    }
