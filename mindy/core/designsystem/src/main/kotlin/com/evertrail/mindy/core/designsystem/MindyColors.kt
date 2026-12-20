package com.evertrail.mindy.core.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.evertrail.mindy.core.neuro.CognitiveCategory

enum class MindyThemeMode { DARK, LIGHT, SYSTEM }

@Immutable
data class MindyPalette(
    val isDark: Boolean,
    val canvas: Color,
    val canvasDeep: Color,
    val surfaceCard: Color,
    val surfaceElevated: Color,
    val surfaceDock: Color,
    val surfaceHero: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val accentOnFill: Color,
    val positive: Color,
    val negative: Color,
    val ritualViolet: Color,
    val ritualVioletSoft: Color,
    val activityOrange: Color,
    val speedCyan: Color,
    val focusSky: Color,
    val memoryViolet: Color,
    val logicRose: Color,
    val flexEmerald: Color,
    val signalCoral: Color,
)

val DarkMindyPalette = MindyPalette(
    isDark = true,
    canvas = Color(0xFF141415),
    canvasDeep = Color(0xFF0F0F10),
    surfaceCard = Color(0xFF19191B),
    surfaceElevated = Color(0xFF232325),
    surfaceDock = Color(0xFF0F0F10),
    surfaceHero = Color(0xFF19191B),
    hairline = Color(0x14EDEDED),
    hairlineStrong = Color(0x24EDEDED),
    textPrimary = Color(0xFFEDEDED),
    textSecondary = Color(0xFFA1A1A6),
    textMuted = Color(0xFF85858B),
    accent = Color(0xFFE59A2B),
    accentOnFill = Color(0xFF141415),
    positive = Color(0xFF4CC38A),
    negative = Color(0xFFE5484D),
    ritualViolet = Color(0xFFE59A2B),
    ritualVioletSoft = Color(0xFFE59A2B),
    activityOrange = Color(0xFFE59A2B),
    speedCyan = Color(0xFF4BB8C9),
    focusSky = Color(0xFF5BA3D9),
    memoryViolet = Color(0xFF9B8CC9),
    logicRose = Color(0xFFC97B9A),
    flexEmerald = Color(0xFF4CC38A),
    signalCoral = Color(0xFFE5484D),
)

val LightMindyPalette = MindyPalette(
    isDark = false,
    canvas = Color(0xFFFAFAFA),
    canvasDeep = Color(0xFFF4F4F5),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF4F4F5),
    surfaceDock = Color(0xFFFFFFFF),
    surfaceHero = Color(0xFFFFFFFF),
    hairline = Color(0x14171717),
    hairlineStrong = Color(0x24171717),
    textPrimary = Color(0xFF171717),
    textSecondary = Color(0xFF525252),
    textMuted = Color(0xFF737373),
    accent = Color(0xFFB45309),
    accentOnFill = Color(0xFFFFFFFF),
    positive = Color(0xFF16A34A),
    negative = Color(0xFFDC2626),
    ritualViolet = Color(0xFFB45309),
    ritualVioletSoft = Color(0xFFB45309),
    activityOrange = Color(0xFFB45309),
    speedCyan = Color(0xFF0E7490),
    focusSky = Color(0xFF1D6FA5),
    memoryViolet = Color(0xFF6D5CAE),
    logicRose = Color(0xFFA6446C),
    flexEmerald = Color(0xFF15803D),
    signalCoral = Color(0xFFDC2626),
)

val LocalMindyPalette = staticCompositionLocalOf { DarkMindyPalette }

/**
 * Compatibility & semantic color token object aligned with the Mindy graphite instrument palette.
 * Existing games reference these constants directly and automatically inherit the matte surfaces.
 */
object MindyColors {
    val Obsidian = Color(0xFF141415)
    val AbyssalDeep = Color(0xFF0F0F10)
    val SurfaceCard = Color(0xFF19191B)
    val SurfaceGlassTop = Color(0xFF232325)
    val SurfaceGlassBottom = Color(0xFF19191B)
    val SurfaceElevated = Color(0xFF232325)
    val Hairline = Color(0x14EDEDED)
    val RimHighlight = Color(0x24EDEDED)
    val TextPrimary = Color(0xFFEDEDED)
    val TextSecondary = Color(0xFFA1A1A6)
    val TextMuted = Color(0xFF85858B)

    // Primary & activity tokens
    val RitualViolet = Color(0xFFE59A2B)
    val RitualVioletSoft = Color(0xFFE59A2B)
    val ActivityOrange = Color(0xFFE59A2B)

    // Legacy aliases mapped cleanly into the matte graphite palette
    val HyperGold = Color(0xFFE59A2B)
    val HyperAmber = Color(0xFFE59A2B)
    val HyperOrange = Color(0xFFE59A2B)
    val MetallicSilver = Color(0xFFA1A1A6)

    // Restrained 5-domain accents
    val SpeedCyan = Color(0xFF4BB8C9)
    val FocusSky = Color(0xFF5BA3D9)
    val MemoryViolet = Color(0xFF9B8CC9)
    val LogicRose = Color(0xFFC97B9A)
    val FlexEmerald = Color(0xFF4CC38A)

    // Preserved aliases used by existing games
    val FocusViolet = Color(0xFF5BA3D9)
    val MemoryAmber = Color(0xFF9B8CC9)
    val FlexMagenta = Color(0xFF4CC38A)
    val LogicEmerald = Color(0xFF4CC38A)

    // Reserved strictly for Stop-Signals, Glitch Brakes, Rule Conflicts & Destructive actions
    val SignalCoral = Color(0xFFE5484D)
}

fun CognitiveCategory.accentColor(): Color = when (this) {
    CognitiveCategory.SPEED -> MindyColors.SpeedCyan
    CognitiveCategory.FOCUS -> MindyColors.FocusSky
    CognitiveCategory.MEMORY -> MindyColors.MemoryViolet
    CognitiveCategory.FLEXIBILITY -> MindyColors.FlexEmerald
    CognitiveCategory.LOGIC -> MindyColors.LogicRose
}

fun CognitiveCategory.accentColor(palette: MindyPalette): Color = when (this) {
    CognitiveCategory.SPEED -> palette.speedCyan
    CognitiveCategory.FOCUS -> palette.focusSky
    CognitiveCategory.MEMORY -> palette.memoryViolet
    CognitiveCategory.FLEXIBILITY -> palette.flexEmerald
    CognitiveCategory.LOGIC -> palette.logicRose
}
