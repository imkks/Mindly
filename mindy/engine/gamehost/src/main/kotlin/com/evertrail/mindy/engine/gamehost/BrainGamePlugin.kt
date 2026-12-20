package com.evertrail.mindy.engine.gamehost

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.evertrail.mindy.core.neuro.AdaptiveStaircase
import com.evertrail.mindy.core.neuro.BiasInsight
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.GameId
import com.evertrail.mindy.core.neuro.TrialEvent
import com.evertrail.mindy.core.sensory.SensoryBridge
import kotlinx.coroutines.flow.StateFlow

data class GameModeOption(
    val id: String,
    val label: String,
    val description: String,
)

data class GameHudState(
    val progressLabel: String = "",
    val progressFraction: Float = 0f,
    val currentTier: Int = 1,
    val accuracyPercent: Int = 100,
    val statusHint: String = "",
    val isFinished: Boolean = false,
)

data class GameSummary(
    val gameId: GameId,
    val modeLabel: String,
    val accuracy: Float,
    val medianRtMs: Long,
    val endTier: Int,
    val trials: List<TrialEvent>,
    val customMetricLabel: String? = null,
    val customMetricValue: String? = null,
    val biasInsights: List<BiasInsight> = emptyList(),
    val plantedThreadTokens: List<String>? = null,
    val plantedThreadLabel: String? = null,
)

interface GameController {
    val hudState: StateFlow<GameHudState>
    val summary: StateFlow<GameSummary?>
    fun start()
    fun pause()
    fun resume()
    fun stop()
}

interface BrainGamePlugin {
    val id: GameId
    val title: String
    val category: CognitiveCategory
    val accentColor: Color
    val instructionSummary: String
    val modes: List<GameModeOption>
    val supportsMemoryThread: Boolean get() = false

    @Composable
    fun CardPreviewGlyph(modifier: Modifier)

    fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController

    @Composable
    fun GameViewport(
        controller: GameController,
        modifier: Modifier,
    )
}
