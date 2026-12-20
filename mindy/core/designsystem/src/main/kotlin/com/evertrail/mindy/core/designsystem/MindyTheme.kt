package com.evertrail.mindy.core.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val MindyDisplayFont = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

val MindyBodyFont = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

val MindyMonoFont = FontFamily.Monospace

object MindyMotion {
    val Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    const val DurationFast = 150
    const val DurationMedium = 200
    const val DurationSlow = 360
}

private fun buildTypography(palette: MindyPalette): Typography = Typography(
    displaySmall = TextStyle(
        fontFamily = MindyDisplayFont,
        fontWeight = FontWeight.Medium,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
        color = palette.textPrimary,
    ),
    headlineMedium = TextStyle(
        fontFamily = MindyDisplayFont,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
        color = palette.textPrimary,
    ),
    titleLarge = TextStyle(
        fontFamily = MindyDisplayFont,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
        color = palette.textPrimary,
    ),
    titleMedium = TextStyle(
        fontFamily = MindyDisplayFont,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
        color = palette.textPrimary,
    ),
    bodyMedium = TextStyle(
        fontFamily = MindyBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp,
        color = palette.textSecondary,
    ),
    labelMedium = TextStyle(
        fontFamily = MindyBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
        color = palette.textSecondary,
    ),
    labelSmall = TextStyle(
        fontFamily = MindyMonoFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum",
        color = palette.textMuted,
    ),
)

@Composable
fun MindyTheme(
    themeMode: MindyThemeMode = MindyThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        MindyThemeMode.DARK -> true
        MindyThemeMode.LIGHT -> false
        MindyThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = if (useDark) DarkMindyPalette else LightMindyPalette
    val colorScheme = remember(palette) {
        if (palette.isDark) {
            darkColorScheme(
                primary = palette.accent,
                onPrimary = palette.accentOnFill,
                secondary = palette.textSecondary,
                onSecondary = palette.canvas,
                tertiary = palette.accent,
                onTertiary = palette.accentOnFill,
                background = palette.canvas,
                onBackground = palette.textPrimary,
                surface = palette.surfaceCard,
                onSurface = palette.textPrimary,
                surfaceVariant = palette.surfaceElevated,
                onSurfaceVariant = palette.textSecondary,
                outline = palette.hairline,
                error = palette.negative,
                onError = palette.textPrimary,
            )
        } else {
            lightColorScheme(
                primary = palette.accent,
                onPrimary = palette.accentOnFill,
                secondary = palette.textSecondary,
                onSecondary = palette.surfaceCard,
                tertiary = palette.accent,
                onTertiary = palette.accentOnFill,
                background = palette.canvas,
                onBackground = palette.textPrimary,
                surface = palette.surfaceCard,
                onSurface = palette.textPrimary,
                surfaceVariant = palette.surfaceElevated,
                onSurfaceVariant = palette.textSecondary,
                outline = palette.hairline,
                error = palette.negative,
                onError = palette.surfaceCard,
            )
        }
    }
    val typography = remember(palette) { buildTypography(palette) }

    CompositionLocalProvider(LocalMindyPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
