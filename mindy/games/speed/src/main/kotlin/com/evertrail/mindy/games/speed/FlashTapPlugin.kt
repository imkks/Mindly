package com.evertrail.mindy.games.speed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.ObsidianCard
import com.evertrail.mindy.core.neuro.AdaptiveStaircase
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.DifficultyCurves
import com.evertrail.mindy.core.neuro.GameId
import com.evertrail.mindy.core.neuro.TelemetryCalculator
import com.evertrail.mindy.core.neuro.TrialEvent
import com.evertrail.mindy.core.sensory.SensoryBridge
import com.evertrail.mindy.engine.gamehost.BrainGamePlugin
import com.evertrail.mindy.engine.gamehost.GameController
import com.evertrail.mindy.engine.gamehost.GameHudState
import com.evertrail.mindy.engine.gamehost.GameModeOption
import com.evertrail.mindy.engine.gamehost.GameSummary
import com.evertrail.mindy.engine.gamehost.ParameterStat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

private enum class FlashPhase { WAIT, FLASH, RECALL, FEEDBACK }

private data class FlashTapUiState(
    val phase: FlashPhase = FlashPhase.WAIT,
    val targets: Set<Int> = emptySet(),
    val selected: Set<Int> = emptySet(),
    val exposureMs: Long = 320L,
)

private class FlashTapController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTrials = 10
    private var currentTrial = 0
    private var isPaused = false
    private var finished = false
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var job: Job? = null
    private var recallStartMs = 0L
    private var maxFlashSpan = 0
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(FlashTapUiState())

    override fun start() {
        currentTrial = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        maxFlashSpan = 0
        nextTrial()
    }

    override fun pause() {
        if (isPaused || finished) return
        isPaused = true
        pauseStartMs = System.currentTimeMillis()
        job?.cancel()
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        val pausedDelta = if (pauseStartMs > 0L) (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L) else 0L
        pauseStartMs = 0L
        when (uiState.value.phase) {
            FlashPhase.RECALL -> pausedAccumMs += pausedDelta
            FlashPhase.FEEDBACK -> nextTrial()
            FlashPhase.WAIT, FlashPhase.FLASH -> launchFlashSequence(uiState.value.targets.size, uiState.value.exposureMs)
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun launchFlashSequence(count: Int, exposure: Long) {
        val targets = (0 until 16).shuffled().take(count).toSet()
        pausedAccumMs = 0L
        uiState.value = FlashTapUiState(phase = FlashPhase.WAIT, targets = targets, exposureMs = exposure)
        updateHud("Focus — $count targets flashing soon")

        job?.cancel()
        job = scope.launch {
            delay(500L)
            if (isPaused || finished) return@launch
            uiState.value = uiState.value.copy(phase = FlashPhase.FLASH)
            sensory.haptics.rhythmPulse()
            delay(exposure)
            if (isPaused || finished) return@launch
            recallStartMs = System.currentTimeMillis()
            pausedAccumMs = 0L
            uiState.value = uiState.value.copy(phase = FlashPhase.RECALL)
            updateHud("Tap all $count flashed tiles (${exposure} ms)")
        }
    }

    private fun nextTrial() {
        if (isPaused || finished) return
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        currentTrial++
        val skill = staircase.effectiveSkillLevel
        val count = DifficultyCurves.bandedInt(skill, floatArrayOf(2.2f, 4.2f, 6.2f, 8.2f, 10.5f), intArrayOf(2, 3, 4, 5, 6, 7))
        val exposure = DifficultyCurves.asymptoticDecayMs(skill, startMs = 460L, floorMs = 60L, halfLifeLevels = 5.0f)
        launchFlashSequence(count, exposure)
    }

    fun tapCell(index: Int) {
        val state = uiState.value
        if (state.phase != FlashPhase.RECALL || isPaused || finished || index in state.selected) return
        val nextSelected = state.selected + index
        uiState.value = state.copy(selected = nextSelected)

        if (index !in state.targets || nextSelected.size == state.targets.size) {
            val correct = nextSelected == state.targets
            val rawRt = (System.currentTimeMillis() - recallStartMs - pausedAccumMs).coerceAtLeast(100L)
            val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
            if (correct) {
                sensory.onHit()
                if (state.targets.size > maxFlashSpan) maxFlashSpan = state.targets.size
            } else {
                sensory.onError()
            }
            val skill = staircase.effectiveSkillLevel
            val preTier = staircase.currentTier
            val targetRt = state.targets.size * DifficultyCurves.asymptoticDecayMs(skill, startMs = 650L, floorMs = 260L, halfLifeLevels = 6.0f) + 350L
            staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.35f)
            trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = preTier))
            uiState.value = uiState.value.copy(phase = FlashPhase.FEEDBACK, selected = nextSelected)
            updateHud(if (correct) "Crisp snapshot!" else "Missed target location")
            job?.cancel()
            job = scope.launch {
                delay(700L)
                if (isPaused || finished) return@launch
                nextTrial()
            }
        } else {
            sensory.haptics.hit()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Flash $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.FLASH_TAP,
            modeLabel = "Iconic Snapshot",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Max Flash Span",
            customMetricValue = if (maxFlashSpan > 0) "$maxFlashSpan tiles" else "—",
        )
    }
}

class FlashTapPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.FLASH_TAP
    override val title = "Flash Tap"
    override val category = CognitiveCategory.SPEED
    override val accentColor = MindyColors.SpeedCyan
    override val instructionSummary =
        "Cyan targets briefly flash across the 4×4 obsidian grid. Hold the silhouette in iconic memory and tap every flashed tile as quickly as possible."
    override val modes = listOf(
        GameModeOption("standard", "Iconic Snapshot", "Adaptive exposure (460 ms → 60 ms) and target count."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val count = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.2f, 4.2f, 6.2f, 8.2f, 10.5f), intArrayOf(2, 3, 4, 5, 6, 7))
        val exposure = DifficultyCurves.asymptoticDecayMs(skillLevel, 460L, 60L, 5.0f)
        return listOf(
            ParameterStat("Targets", "$count tiles"),
            ParameterStat("Exposure", "$exposure ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val gap = 3.dp.toPx()
            val cell = (size.minDimension - gap * 3f) / 4f
            val lit = setOf(1, 6, 10, 14)
            for (r in 0..3) {
                for (c in 0..3) {
                    val idx = r * 4 + c
                    drawRoundRect(
                        color = if (idx in lit) MindyColors.SpeedCyan else MindyColors.SurfaceElevated,
                        topLeft = Offset(c * (cell + gap), r * (cell + gap)),
                        size = Size(cell, cell),
                        cornerRadius = CornerRadius(3.dp.toPx()),
                    )
                }
            }
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = FlashTapController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as FlashTapController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            ObsidianCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                cornerRadius = 22.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (row in 0..3) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (col in 0..3) {
                                val idx = row * 4 + col
                                val isTarget = idx in state.targets
                                val isSelected = idx in state.selected
                                val isFlashedTarget = state.phase == FlashPhase.FLASH && isTarget
                                val isRecalledSelected = state.phase == FlashPhase.RECALL && isSelected
                                val isFeedbackHit = state.phase == FlashPhase.FEEDBACK && isTarget && isSelected
                                val isFeedbackMissed = state.phase == FlashPhase.FEEDBACK && isTarget && !isSelected
                                val isFeedbackWrong = state.phase == FlashPhase.FEEDBACK && !isTarget && isSelected
                                val isActive = isFlashedTarget || isRecalledSelected || isFeedbackHit || isFeedbackMissed || isFeedbackWrong

                                val accent = when {
                                    isFlashedTarget -> MindyColors.SpeedCyan
                                    isRecalledSelected -> MindyColors.SpeedCyan
                                    isFeedbackHit -> MindyColors.LogicEmerald
                                    isFeedbackMissed -> MindyColors.HyperAmber
                                    isFeedbackWrong -> MindyColors.SignalCoral
                                    else -> MindyColors.MetallicSilver.copy(alpha = 0.28f)
                                }

                                val fillBrush = when {
                                    isFlashedTarget -> Brush.radialGradient(
                                        listOf(MindyColors.HyperGold.copy(alpha = 0.85f), MindyColors.SpeedCyan),
                                    )
                                    isRecalledSelected -> Brush.verticalGradient(
                                        listOf(MindyColors.SpeedCyan.copy(alpha = 0.88f), MindyColors.SpeedCyan.copy(alpha = 0.56f)),
                                    )
                                    isFeedbackHit -> Brush.verticalGradient(
                                        listOf(MindyColors.LogicEmerald, MindyColors.LogicEmerald.copy(alpha = 0.65f)),
                                    )
                                    isFeedbackMissed -> Brush.verticalGradient(
                                        listOf(MindyColors.HyperAmber.copy(alpha = 0.90f), MindyColors.HyperAmber.copy(alpha = 0.55f)),
                                    )
                                    isFeedbackWrong -> Brush.verticalGradient(
                                        listOf(MindyColors.SignalCoral, MindyColors.SignalCoral.copy(alpha = 0.65f)),
                                    )
                                    else -> Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Transparent),
                                    )
                                }

                                MachinedTouchPad(
                                    accentColor = accent,
                                    onClick = {
                                        if (state.phase == FlashPhase.RECALL) {
                                            ctrl.tapCell(idx)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize(),
                                    height = 64.dp,
                                    active = isActive,
                                    enabled = true,
                                    cornerRadius = 16.dp,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(fillBrush),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            EllipticalContactShadow(width = 240.dp, height = 24.dp)
        }
    }
}
