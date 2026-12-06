package com.kimi.englishlessonapp.ui.theme

import android.content.res.AssetManager
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight

/**
 * The bundled OFL faces (SPEC "Theme & type"): **Lato** for display/headline/title and **Inter** for
 * body/label. Both are packaged under `assets/fonts` and loaded from the APK — nothing is fetched at
 * runtime. [FontCoverageTest] asserts every Polish diacritic exists in each face, so Polish glosses can
 * never render a tofu box.
 */
object LessonFonts {
    const val LATO_REGULAR = "fonts/Lato-Regular.ttf"
    const val LATO_BOLD = "fonts/Lato-Bold.ttf"
    const val INTER_VARIABLE = "fonts/Inter-Variable.ttf"

    /** Every bundled face path, for the coverage test. */
    val bundledFaces = listOf(LATO_REGULAR, LATO_BOLD, INTER_VARIABLE)

    fun lato(assets: AssetManager): FontFamily = FontFamily(
        Font(LATO_REGULAR, assets, weight = FontWeight.Normal),
        Font(LATO_BOLD, assets, weight = FontWeight.Bold),
    )

    fun inter(assets: AssetManager): FontFamily = FontFamily(
        Font(INTER_VARIABLE, assets, weight = FontWeight.Normal),
        Font(
            INTER_VARIABLE,
            assets,
            weight = FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.weight(500)),
        ),
        Font(
            INTER_VARIABLE,
            assets,
            weight = FontWeight.SemiBold,
            variationSettings = FontVariation.Settings(FontVariation.weight(600)),
        ),
        Font(
            INTER_VARIABLE,
            assets,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700)),
        ),
    )
}

/** Builds the M3 type scale with Lato display/headline/title and Inter body/label. */
fun lessonTypography(assets: AssetManager): Typography {
    val base = Typography()
    val display = LessonFonts.lato(assets)
    val body = LessonFonts.inter(assets)
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = display),
        displayMedium = base.displayMedium.copy(fontFamily = display),
        displaySmall = base.displaySmall.copy(fontFamily = display),
        headlineLarge = base.headlineLarge.copy(fontFamily = display),
        headlineMedium = base.headlineMedium.copy(fontFamily = display),
        headlineSmall = base.headlineSmall.copy(fontFamily = display),
        titleLarge = base.titleLarge.copy(fontFamily = display),
        titleMedium = base.titleMedium.copy(fontFamily = display),
        titleSmall = base.titleSmall.copy(fontFamily = display),
        bodyLarge = base.bodyLarge.copy(fontFamily = body),
        bodyMedium = base.bodyMedium.copy(fontFamily = body),
        bodySmall = base.bodySmall.copy(fontFamily = body),
        labelLarge = base.labelLarge.copy(fontFamily = body),
        labelMedium = base.labelMedium.copy(fontFamily = body),
        labelSmall = base.labelSmall.copy(fontFamily = body),
    )
}
