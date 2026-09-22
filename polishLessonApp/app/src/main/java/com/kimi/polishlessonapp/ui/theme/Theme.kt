package com.kimi.polishlessonapp.ui.theme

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

/** Fixed light scheme — no dynamic color, no Monet (SPEC "Theme & type"). */
val LessonLightColors: ColorScheme = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = TealContainer,
    onPrimaryContainer = OnTealContainer,
    secondary = Sand,
    onSecondary = Color.White,
    secondaryContainer = SandContainer,
    onSecondaryContainer = OnSandContainer,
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

/** Designed dark scheme (not an auto-inversion): teal lifts, surfaces deepen. */
val LessonDarkColors: ColorScheme = darkColorScheme(
    primary = TealNight,
    onPrimary = OnTealNight,
    primaryContainer = TealContainerNight,
    onPrimaryContainer = OnTealContainerNight,
    secondary = SandNight,
    onSecondary = OnTealNight,
    secondaryContainer = SandContainerNight,
    onSecondaryContainer = OnSandContainerNight,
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
fun PolishLessonAppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val assets = LocalContext.current.assets
    val typography = remember(assets) { lessonTypography(assets) }
    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
        MaterialTheme(
            colorScheme = lessonColorScheme(darkTheme),
            typography = typography,
            content = content,
        )
    }
}
