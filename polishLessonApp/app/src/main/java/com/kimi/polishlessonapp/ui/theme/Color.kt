package com.kimi.polishlessonapp.ui.theme

import androidx.compose.ui.graphics.Color

// Static teal-seeded Material 3 Expressive palette. Light and dark are **both designed** and the
// schemes are fixed constants — there is deliberately no dynamic/Monet color (SPEC "Theme & type").
// All text pairings meet WCAG AA (>= 4.5:1) and non-text/borders >= 3:1 against their backgrounds.

// ---- Light ----
val Teal = Color(0xFF00695C)
val TealLight = Color(0xFF4DB6AC)
val TealContainer = Color(0xFFB2DFDB)
val OnTealContainer = Color(0xFF00201A)
val Sand = Color(0xFF4E615C)
val SandContainer = Color(0xFFD0E8E2)
val OnSandContainer = Color(0xFF0B1F1B)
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
val TealNight = Color(0xFF80CBC4)
val OnTealNight = Color(0xFF003731)
val TealContainerNight = Color(0xFF004D40)
val OnTealContainerNight = Color(0xFFA7F0E6)
val SandNight = Color(0xFFB4CCC5)
val SandContainerNight = Color(0xFF354B45)
val OnSandContainerNight = Color(0xFFD0E8E2)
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

// Colorblind-safe grade palette: each grade also carries a glyph and a label, so color is never the
// only signal (SPEC "Review screen" / "Accessibility"). Chosen for white-on-fill >= 4.5:1 and for
// >= 3:1 against both the light and dark surfaces (theme fixed in ThemeTest).
val GradeAgain = Color(0xFFC62828)
val GradeHard = Color(0xFF9A5B00)
val GradeGood = Color(0xFF1B6E5F)
val GradeEasy = Color(0xFF1E6FCB)
