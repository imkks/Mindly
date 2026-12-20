package com.evertrail.mindy.core.designsystem

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.JoinInner
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.ScatterPlot
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Spellcheck
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.GameId

object GameIconCatalog {
    fun iconFor(gameId: GameId): ImageVector = when (gameId) {
        // Speed (6)
        GameId.SIGNAL_SWEEP -> Icons.Rounded.TrackChanges
        GameId.FLASH_TAP -> Icons.Rounded.Bolt
        GameId.RAPID_COMPARE -> Icons.AutoMirrored.Rounded.CompareArrows
        GameId.PERIPHERAL_PULSE -> Icons.Rounded.Radar
        GameId.VELOCITY_GRID -> Icons.Rounded.Speed
        GameId.BLINK_CATCH -> Icons.Rounded.FlashOn

        // Focus (13)
        GameId.FOCUS_GRID -> Icons.Rounded.Tag
        GameId.DUAL_ATTENTION -> Icons.Rounded.CenterFocusStrong
        GameId.COLOR_INTERFERENCE -> Icons.Rounded.Palette
        GameId.TARGET_DRIFT -> Icons.Rounded.ScatterPlot
        GameId.NOISE_FILTER -> Icons.Rounded.FilterAlt
        GameId.INHIBIT_GATE -> Icons.Rounded.Shield
        GameId.GLITCH_SENSE -> Icons.Rounded.Memory
        GameId.LEAD_LINE -> Icons.Rounded.Timeline
        GameId.TEMPO_BIND -> Icons.Rounded.GraphicEq
        GameId.REALITY_DRIFT -> Icons.Rounded.Waves
        GameId.SOUND_DETECTIVE -> Icons.Rounded.Insights
        GameId.RECEIPT_DETECTIVE -> Icons.AutoMirrored.Rounded.ReceiptLong
        GameId.SPOT_THE_DIFFERENCE -> Icons.Rounded.Difference

        // Memory (11)
        GameId.MEMORY_MATRIX -> Icons.Rounded.Apps
        GameId.NUMBER_ECHO -> Icons.Rounded.Pin
        GameId.PATTERN_RECALL -> Icons.Rounded.GridOn
        GameId.ECHO_STACK -> Icons.Rounded.Layers
        GameId.FRAGMENT_LINK -> Icons.Rounded.Link
        GameId.PERCEPTION_GAP -> Icons.Rounded.Visibility
        GameId.GHOST_PATH -> Icons.Rounded.Route
        GameId.ECHO_GRID -> Icons.Rounded.GridView
        GameId.MARKET_RUN -> Icons.Rounded.ShoppingBasket
        GameId.ROOM_RECALL_3D -> Icons.Rounded.ViewInAr
        GameId.SCENE_RECALL -> Icons.Rounded.AutoAwesome

        // Flexibility (10)
        GameId.RULE_SWITCH -> Icons.AutoMirrored.Rounded.CompareArrows
        GameId.SHAPE_SORT -> Icons.Rounded.Category
        GameId.MULTI_MATCH -> Icons.Rounded.JoinInner
        GameId.CONTEXT_SWITCH -> Icons.Rounded.SwapHoriz
        GameId.MENTAL_SPRINT -> Icons.AutoMirrored.Rounded.DirectionsRun
        GameId.PHASE_SHIFT -> Icons.Rounded.Tune
        GameId.CROSS_WIRE -> Icons.Rounded.Hub
        GameId.SPLIT_SELF -> Icons.Rounded.Workspaces
        GameId.RAPID_LEXICON -> Icons.Rounded.Spellcheck
        GameId.ROTATE_SOLVE_3D -> Icons.Rounded.Autorenew

        // Logic (11)
        GameId.SEQUENCE_BUILDER -> Icons.Rounded.FormatListNumbered
        GameId.LOGIC_CHAINS -> Icons.Rounded.AccountTree
        GameId.SYMBOL_SHIFT -> Icons.Rounded.Transform
        GameId.PATH_ARCHITECT -> Icons.Rounded.LinearScale
        GameId.LOGIC_THREAD -> Icons.Rounded.Extension
        GameId.BIG_BET -> Icons.Rounded.Casino
        GameId.PRIOR_SHIFT -> Icons.AutoMirrored.Rounded.TrendingUp
        GameId.BIAS_MIRROR -> Icons.Rounded.Balance
        GameId.CHANGE_RIGHT -> Icons.Rounded.Payments
        GameId.ERRAND_MASTER -> Icons.Rounded.Checklist
        GameId.PACK_IT_3D -> Icons.Rounded.Inventory2
    }
}

fun CognitiveCategory.usesAmberTile(): Boolean =
    this == CognitiveCategory.SPEED ||
        this == CognitiveCategory.MEMORY ||
        this == CognitiveCategory.LOGIC

fun CognitiveCategory.luxuryAccent(): Color = this.accentColor()
