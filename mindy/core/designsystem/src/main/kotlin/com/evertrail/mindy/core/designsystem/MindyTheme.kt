package com.evertrail.mindy.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val MindyDisplayFont = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
)

val MindyBodyFont = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

private fun buildTypography(palette: MindyPalette): Typography = Typography(
    displaySmall = TextStyle(
        fontFamily = MindyDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum",
        color = palette.textPrimary,
    ),
    headlineMedium = TextStyle(
        fontFamily = MindyDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp,
        fontFeatureSettings = "tnum",
        color = palette.textPrimary,
    ),
    titleLarge = TextStyle(
        fontFamily = MindyDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum",
        color = palette.textPrimary,
    ),
    titleMedium = TextStyle(
        fontFamily = MindyDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
        color = palette.textPrimary,
    ),
    bodyMedium = TextStyle(
        fontFamily = MindyBodyFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = palette.textSecondary,
    ),
    labelMedium = TextStyle(
        fontFamily = MindyBodyFont,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum",
        color = palette.textSecondary,
    ),
    labelSmall = TextStyle(
        fontFamily = MindyBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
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
                primary = palette.ritualViolet,
                onPrimary = Color.White,
                secondary = palette.speedCyan,
                onSecondary = palette.canvas,
                tertiary = palette.activityOrange,
                onTertiary = Color.White,
                background = palette.canvas,
                onBackground = palette.textPrimary,
                surface = palette.surfaceCard,
                onSurface = palette.textPrimary,
                surfaceVariant = palette.surfaceElevated,
                onSurfaceVariant = palette.textSecondary,
                outline = palette.hairline,
                error = palette.signalCoral,
                onError = Color.White,
            )
        } else {
            lightColorScheme(
                primary = palette.ritualViolet,
                onPrimary = Color.White,
                secondary = palette.speedCyan,
                onSecondary = Color.White,
                tertiary = palette.activityOrange,
                onTertiary = Color.White,
                background = palette.canvas,
                onBackground = palette.textPrimary,
                surface = palette.surfaceCard,
                onSurface = palette.textPrimary,
                surfaceVariant = palette.surfaceElevated,
                onSurfaceVariant = palette.textSecondary,
                outline = palette.hairline,
                error = palette.signalCoral,
                onError = Color.White,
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
