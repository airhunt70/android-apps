package com.kimi.englishlessonapp.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * Whether the user asked to reduce motion. Populated once at the app root from the pref **and** the
 * system animation scale, so any screen can read it without re-deriving it.
 */
val LocalReduceMotion = staticCompositionLocalOf { false }

/**
 * The active scheme's dark flag. Theme-derived colors (e.g. the per-block pastel surfaces) read this
 * instead of `isSystemInDarkTheme()` so they stay consistent with whichever scheme [EnglishLessonAppTheme]
 * actually applied — including an explicit `darkTheme = false` on a system-dark device.
 */
val LocalDarkTheme = staticCompositionLocalOf { false }

/** Fixed light scheme — no dynamic color, no Monet (SPEC "Theme & type"). */
val LessonLightColors: ColorScheme = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    primaryContainer = BlueContainer,
    onPrimaryContainer = OnBlueContainer,
    secondary = Steel,
    onSecondary = Color.White,
    secondaryContainer = SteelContainer,
    onSecondaryContainer = OnSteelContainer,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
)

/** Designed dark scheme (not an auto-inversion): blue lifts, surfaces deepen. */
val LessonDarkColors: ColorScheme = darkColorScheme(
    primary = BlueNight,
    onPrimary = OnBlueNight,
    primaryContainer = BlueContainerNight,
    onPrimaryContainer = OnBlueContainerNight,
    secondary = SteelNight,
    onSecondary = OnSteelNight,
    secondaryContainer = SteelContainerNight,
    onSecondaryContainer = OnSteelContainerNight,
    background = Night,
    onBackground = InkNight,
    surface = Night,
    onSurface = InkNight,
    surfaceVariant = SurfaceVariantNight,
    onSurfaceVariant = OnSurfaceVariantNight,
    outline = OutlineNight,
    outlineVariant = OutlineVariantNight,
    error = ErrorNight,
    onError = OnErrorNight,
    errorContainer = ErrorContainerNight,
    onErrorContainer = OnErrorContainerNight,
)

/** The single source of the app's scheme selection; both branches are static constants. */
fun lessonColorScheme(darkTheme: Boolean): ColorScheme =
    if (darkTheme) LessonDarkColors else LessonLightColors

@Composable
fun EnglishLessonAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val assets = LocalContext.current.assets
    val typography = remember(assets) { lessonTypography(assets) }
    CompositionLocalProvider(
        LocalReduceMotion provides reduceMotion,
        LocalDarkTheme provides darkTheme,
    ) {
        MaterialTheme(
            colorScheme = lessonColorScheme(darkTheme),
            typography = typography,
            content = content,
        )
    }
}
