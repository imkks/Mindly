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
    canvas = Color(0xFF0B0D14),
    canvasDeep = Color(0xFF080A10),
    surfaceCard = Color(0xFF131722),
    surfaceElevated = Color(0xFF1A1F2E),
    surfaceDock = Color(0xF2141824),
    surfaceHero = Color(0xFF151424),
    hairline = Color(0xFF232A3B),
    hairlineStrong = Color(0xFF2E374C),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF64748B),
    ritualViolet = Color(0xFF7C5CFF),
    ritualVioletSoft = Color(0xFF9B82FF),
    activityOrange = Color(0xFFF97316),
    speedCyan = Color(0xFF22D3EE),
    focusSky = Color(0xFF38BDF8),
    memoryViolet = Color(0xFFA78BFA),
    logicRose = Color(0xFFF472B6),
    flexEmerald = Color(0xFF34D399),
    signalCoral = Color(0xFFFB7185),
)

val LightMindyPalette = MindyPalette(
    isDark = false,
    canvas = Color(0xFFF8FAFC),
    canvasDeep = Color(0xFFF1F5F9),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFF1F5F9),
    surfaceDock = Color(0xF5FFFFFF),
    surfaceHero = Color(0xFFF4F1FF),
    hairline = Color(0xFFE2E8F0),
    hairlineStrong = Color(0xFFCBD5E1),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B),
    ritualViolet = Color(0xFF6D4AFF),
    ritualVioletSoft = Color(0xFF8B6EFF),
    activityOrange = Color(0xFFEA580C),
    speedCyan = Color(0xFF0891B2),
    focusSky = Color(0xFF0284C7),
    memoryViolet = Color(0xFF7C3AED),
    logicRose = Color(0xFFDB2777),
    flexEmerald = Color(0xFF059669),
    signalCoral = Color(0xFFE11D48),
)

val LocalMindyPalette = staticCompositionLocalOf { DarkMindyPalette }

/**
 * Compatibility & semantic color token object aligned with the Mindy Neuro-Minimalist palette.
 * Existing games reference these constants directly and automatically inherit the clean matte look.
 */
object MindyColors {
    val Obsidian = Color(0xFF0B0D14)
    val AbyssalDeep = Color(0xFF080A10)
    val SurfaceCard = Color(0xFF131722)
    val SurfaceGlassTop = Color(0xFF181D2B)
    val SurfaceGlassBottom = Color(0xFF131722)
    val SurfaceElevated = Color(0xFF1A1F2E)
    val Hairline = Color(0xFF232A3B)
    val RimHighlight = Color(0xFF2D3548)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)

    // Primary & activity tokens
    val RitualViolet = Color(0xFF7C5CFF)
    val RitualVioletSoft = Color(0xFF9B82FF)
    val ActivityOrange = Color(0xFFF97316)

    // Legacy aliases mapped cleanly into the matte palette
    val HyperGold = Color(0xFFFBBF24)
    val HyperAmber = Color(0xFFF59E0B)
    val HyperOrange = Color(0xFFF97316)
    val MetallicSilver = Color(0xFF94A3B8)

    // Synchronized 5-domain accents
    val SpeedCyan = Color(0xFF22D3EE)
    val FocusSky = Color(0xFF38BDF8)
    val MemoryViolet = Color(0xFFA78BFA)
    val LogicRose = Color(0xFFF472B6)
    val FlexEmerald = Color(0xFF34D399)

    // Preserved aliases used by existing games
    val FocusViolet = Color(0xFF38BDF8)
    val MemoryAmber = Color(0xFFA78BFA)
    val FlexMagenta = Color(0xFF34D399)
    val LogicEmerald = Color(0xFF34D399)

    // Reserved strictly for Stop-Signals, Glitch Brakes, Rule Conflicts & Destructive actions
    val SignalCoral = Color(0xFFFB7185)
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
