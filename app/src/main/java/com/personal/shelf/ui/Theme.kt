package com.personal.shelf.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/*
 * Sequel's look: monochrome. Its accent colour is plain white in dark mode and black in light mode
 * (text on the accent flips the other way), on a pure black (or white) background, with slightly
 * blue-tinted greys for buttons and cards. There's no brand hue: the posters bring the colour.
 * Wallpaper colours (Material You) are left out on purpose here; the details page takes its own
 * colours from the title's poster instead (see detail/PosterColors.kt).
 */
private val DarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF2A2A35),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFC4C4D0),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF1E1E29),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFFFFC107),
    onTertiary = Color.Black,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C26),
    onSurfaceVariant = Color(0xFF9B9BAA),
    surfaceTint = Color.White,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0D0D14),
    surfaceContainer = Color(0xFF15151E),
    surfaceContainerHigh = Color(0xFF1E1E29),
    surfaceContainerHighest = Color(0xFF282834),
    surfaceBright = Color(0xFF31323D),
    surfaceDim = Color.Black,
    outline = Color(0xFF3A3A48),
    outlineVariant = Color(0xFF24242E),
    inverseSurface = Color.White,
    inverseOnSurface = Color.Black,
    inversePrimary = Color.Black,
    error = Color(0xFFFF453A),
    onError = Color.Black,
    scrim = Color.Black,
)

private val LightColors = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4E4EA),
    onPrimaryContainer = Color.Black,
    secondary = Color(0xFF3C3C46),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF0F0F2),
    onSecondaryContainer = Color.Black,
    tertiary = Color(0xFFB98900),
    onTertiary = Color.White,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFF0F0F2),
    onSurfaceVariant = Color(0xFF6C6C78),
    surfaceTint = Color.Black,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F7F9),
    surfaceContainer = Color(0xFFF2F2F5),
    surfaceContainerHigh = Color(0xFFEBEBEF),
    surfaceContainerHighest = Color(0xFFE4E4EA),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE4E4EA),
    outline = Color(0xFFC6C6CE),
    outlineVariant = Color(0xFFE4E4EA),
    inverseSurface = Color.Black,
    inverseOnSurface = Color.White,
    inversePrimary = Color.White,
    error = Color(0xFFD70015),
    onError = Color.White,
)

private val Base = Typography()

/**
 * Bold, tight headings like iOS's large titles (Sequel's screen titles are 34-point bold), with the
 * body text left as it is.
 */
val ShelfTypography = Typography(
    displaySmall = Base.displaySmall.copy(fontWeight = FontWeight.Bold),
    headlineLarge = Base.headlineLarge.copy(
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 41.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = Base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 25.sp),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = Base.bodyLarge,
    bodyMedium = Base.bodyMedium,
    bodySmall = Base.bodySmall,
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = Base.labelMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = Base.labelSmall,
)

@Composable
fun ShelfTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = ShelfTypography,
        content = content,
    )
}
