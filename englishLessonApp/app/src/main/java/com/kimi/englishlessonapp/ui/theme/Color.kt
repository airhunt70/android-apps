package com.kimi.englishlessonapp.ui.theme

import androidx.compose.ui.graphics.Color

// Static blue-seeded Material 3 Expressive palette. Light and dark are **both designed** and the
// schemes are fixed constants — there is deliberately no dynamic/Monet color (SPEC "Theme & type").
// All text pairings meet WCAG AA (>= 4.5:1) and non-text/borders >= 3:1 against their backgrounds.
// A per-block pastel surface palette (blocks 4–8) colors the lesson **list** only — see
// BlockSurfaceLight/BlockSurfaceDark below — while the reader stays on the neutral surface.

// ---- Light ----
val Blue = Color(0xFF1E6FCB)
val BlueLight = Color(0xFF64B5F6)
val BlueContainer = Color(0xFFD6E4F7)
val OnBlueContainer = Color(0xFF001B3F)
val Steel = Color(0xFF435E75)
val SteelContainer = Color(0xFFD4E4F5)
val OnSteelContainer = Color(0xFF0B1F2E)
val Paper = Color(0xFFFBF9F5)
val Ink = Color(0xFF191C1B)
val SurfaceVariantLight = Color(0xFFDCE5E1)
val OnSurfaceVariantLight = Color(0xFF404946)
val OutlineLight = Color(0xFF707976)
val OutlineVariantLight = Color(0xFFBFC9C4)
val ErrorLight = Color(0xFFB3261E)
val OnErrorLight = Color(0xFFFFFFFF)
val ErrorContainerLight = Color(0xFFF9DEDC)
val OnErrorContainerLight = Color(0xFF410E0B)

// ---- Dark ----
val BlueNight = Color(0xFF9FC7FF)
val OnBlueNight = Color(0xFF00315E)
val BlueContainerNight = Color(0xFF1B4F7D)
val OnBlueContainerNight = Color(0xFFD6E4FF)
val SteelNight = Color(0xFFAEC6E3)
val OnSteelNight = Color(0xFF0B1F2E)
val SteelContainerNight = Color(0xFF2E4A5F)
val OnSteelContainerNight = Color(0xFFD4E4F5)
val Night = Color(0xFF101413)
val InkNight = Color(0xFFE1E3E0)
val SurfaceVariantNight = Color(0xFF3F4946)
val OnSurfaceVariantNight = Color(0xFFBEC9C4)
val OutlineNight = Color(0xFF899390)
val OutlineVariantNight = Color(0xFF3F4946)
val ErrorNight = Color(0xFFF2B8B5)
val OnErrorNight = Color(0xFF601410)
val ErrorContainerNight = Color(0xFF8C1D18)
val OnErrorContainerNight = Color(0xFFF9DEDC)

// ---- Per-block pastel surfaces (blocks 4–8) ----
// A joyful pastel background per block on the lesson LIST, with dark text on top (SPEC "Theme &
// type"). The reader stays neutral; these tints never reach the reading surface. Light pastels are
// L ≈ 85–92% (soft, clearly colored, never fighting the text) and the dark pairs are designed
// separately (dark saturated, not an auto-inversion of the light pastel). Every on/surface pairing
// is >= 4.5:1, asserted in ThemeTest. The block hue matches BlockAccentColors so a row's accent bar
// and its background belong to the same family.

val BlockSurfaceLight: Map<Int, Color> = mapOf(
    4 to Color(0xFFCFE9F0), // turquoise / blue
    5 to Color(0xFFD7EBD2), // green
    6 to Color(0xFFF9E3A3), // sunny yellow-orange
    7 to Color(0xFFE2D9F2), // purple / lavender
    8 to Color(0xFFF7D8DC), // coral / pink
)

val OnBlockSurfaceLight: Map<Int, Color> = mapOf(
    4 to Color(0xFF0B3B46), // deep teal on turquoise
    5 to Color(0xFF12331F), // deep green on green
    6 to Color(0xFF4A3408), // deep amber on yellow-orange
    7 to Color(0xFF2E2350), // deep violet on lavender
    8 to Color(0xFF4A1420), // deep rose on coral
)

val BlockSurfaceDark: Map<Int, Color> = mapOf(
    4 to Color(0xFF14525E), // dark turquoise
    5 to Color(0xFF1C4A2E), // dark green
    6 to Color(0xFF5A4310), // dark golden-olive
    7 to Color(0xFF3A2E6B), // dark violet
    8 to Color(0xFF5E2338), // dark rose
)

val OnBlockSurfaceDark: Map<Int, Color> = mapOf(
    4 to Color(0xFFD6F0F4), // pale cyan on dark turquoise
    5 to Color(0xFFD9F0DC), // pale green on dark green
    6 to Color(0xFFF7E9C8), // pale amber on dark olive
    7 to Color(0xFFE4DDF6), // pale lavender on dark violet
    8 to Color(0xFFF5D6DE), // pale pink on dark rose
)

// ---- Per-block accent, dark-mode variant (blocks 4–8) ----
// The light accent hues (BlockAccentColors) sit on a light pastel where they clear 3:1, but on a
// DARK pastel the same mid-tone hue drops to 1.66–1.99:1 — the 4dp edge bar would all but vanish at
// night. This lifted variant keeps the same hue family with a higher luminance so the bar stays a
// visible accent in dark mode: each is >= 3:1 against its dark pastel surface (and well above it
// against Night). Asserted in ThemeTest.
val BlockAccentDark: Map<Int, Color> = mapOf(
    4 to Color(0xFF8FC2FF), // light blue — the foundation
    5 to Color(0xFF7FD9C4), // light green — growth
    6 to Color(0xFFF0C070), // light amber — attention
    7 to Color(0xFFC3AEFF), // light violet — advanced
    8 to Color(0xFFFF9BB4), // light pink-red — mastery
)

// Colorblind-safe grade palette: each grade also carries a glyph and a label, so color is never the
// only signal (SPEC "Review screen" / "Accessibility"). Chosen for white-on-fill >= 4.5:1 and for
// >= 3:1 against both the light and dark surfaces (theme fixed in ThemeTest).
val GradeAgain = Color(0xFFC62828)
val GradeHard = Color(0xFF9A5B00)
val GradeGood = Color(0xFF1B6E5F)
val GradeEasy = Color(0xFF1E6FCB)
