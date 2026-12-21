package com.evertrail.mindy.games.memory

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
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
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

private enum class PatternPhase { SHOWING, DELAY, INPUT, FEEDBACK }

private data class PatternUiState(
    val gridDim: Int = 4,
    val phase: PatternPhase = PatternPhase.SHOWING,
    val activeLitCell: Int? = null,
    val sequence: List<Int> = emptyList(),
    val patternSet: Set<Int> = emptySet(),
    val userInput: List<Int> = emptyList(),
    val isSequenceMode: Boolean = true,
    val lastCorrect: Boolean? = null,
)

private class PatternRecallController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isSequence = modeId != "spatial_block"
    private val totalRounds = 7
    private var currentRound = 0
    private var sequence = emptyList<Int>()
    private var inputStartMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private var job: Job? = null
    private var maxPatternSpan = 0
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(PatternUiState(isSequenceMode = isSequence))

    override fun start() {
        currentRound = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        maxPatternSpan = 0
        nextRound()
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
        val delta = if (pauseStartMs > 0L) (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L) else 0L
        pauseStartMs = 0L
        when (uiState.value.phase) {
            PatternPhase.INPUT -> pausedAccumMs += delta
            PatternPhase.FEEDBACK -> nextRound()
            PatternPhase.SHOWING, PatternPhase.DELAY -> {
                currentRound = (currentRound - 1).coerceAtLeast(0)
                nextRound()
            }
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun nextRound() {
        if (isPaused || finished) return
        if (currentRound >= totalRounds) {
            finishSession()
            return
        }
        currentRound++
        val skill = staircase.effectiveSkillLevel
        val dim = if (skill >= 8.0f) 5 else 4
        val cellCount = dim * dim
        val rawSpan = DifficultyCurves.bandedInt(skill, floatArrayOf(2.2f, 3.8f, 5.4f, 7.0f, 8.6f, 10.2f, 12.0f), intArrayOf(3, 4, 5, 6, 7, 8, 9, 10))
        val span = if (isSequence) rawSpan.coerceAtMost(cellCount) else rawSpan.coerceAtMost(cellCount / 2)
        val flashMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 560L, floorMs = 210L, halfLifeLevels = 5.5f)
        val blockEncodeMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 1750L, floorMs = 680L, halfLifeLevels = 5.5f)
        val delayMs = DifficultyCurves.lerpLong(skill, atL1 = 700L, atL10 = 1500L)
        sequence = (0 until cellCount).shuffled().take(span)
        pausedAccumMs = 0L

        uiState.value = PatternUiState(
            gridDim = dim,
            phase = PatternPhase.SHOWING,
            sequence = sequence,
            patternSet = sequence.toSet(),
            isSequenceMode = isSequence,
        )
        updateHud(if (isSequence) "Watch the $span-tile sequence" else "Memorize the $span-tile pattern")

        job?.cancel()
        job = scope.launch {
            delay(400L)
            if (isPaused || finished) return@launch
            if (isSequence) {
                for ((idx, tile) in sequence.withIndex()) {
                    if (isPaused || finished) return@launch
                    sensory.onTone(idx % 10)
                    uiState.value = uiState.value.copy(activeLitCell = tile)
                    delay(flashMs)
                    if (isPaused || finished) return@launch
                    uiState.value = uiState.value.copy(activeLitCell = null)
                    delay((flashMs * 0.35f).toLong().coerceAtLeast(80L))
                }
            } else {
                sensory.onTone(5)
                delay(blockEncodeMs)
            }
            if (isPaused || finished) return@launch
            uiState.value = uiState.value.copy(phase = PatternPhase.DELAY, activeLitCell = null)
            updateHud("Hold it in memory…")
            delay(delayMs)
            if (isPaused || finished) return@launch
            inputStartMs = System.currentTimeMillis()
            pausedAccumMs = 0L
            uiState.value = uiState.value.copy(phase = PatternPhase.INPUT)
            updateHud(if (isSequence) "Tap the tiles in exact order" else "Tap all $span tiles")
        }
    }

    fun tapCell(index: Int) {
        val state = uiState.value
        if (state.phase != PatternPhase.INPUT || isPaused || finished || index in state.userInput) return

        val nextInput = state.userInput + index
        sensory.onTone(nextInput.size % 10)
        uiState.value = state.copy(userInput = nextInput)

        val wrongEarly = if (isSequence) {
            sequence.getOrNull(nextInput.lastIndex) != index
        } else {
            index !in state.patternSet
        }

        if (wrongEarly || nextInput.size == sequence.size) {
            val correct = if (isSequence) nextInput == sequence else nextInput.toSet() == state.patternSet
            val rawRt = (System.currentTimeMillis() - inputStartMs - pausedAccumMs).coerceAtLeast(100L)
            val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
            if (correct) {
                sensory.onHit()
                if (sequence.size > maxPatternSpan) maxPatternSpan = sequence.size
            } else {
                sensory.onError()
            }
            val preTier = staircase.currentTier
            staircase.recordTrial(correct, weight = 1.3f)
            trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = preTier))
            uiState.value = uiState.value.copy(phase = PatternPhase.FEEDBACK, userInput = nextInput, lastCorrect = correct)
            updateHud(if (correct) "Exact pattern!" else "Mismatch — try rehearsing the shape")
            job?.cancel()
            job = scope.launch {
                delay(850L)
                if (isPaused || finished) return@launch
                nextRound()
            }
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Round $currentRound / $totalRounds",
            progressFraction = (currentRound - 1).coerceAtLeast(0).toFloat() / totalRounds.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.PATTERN_RECALL,
            modeLabel = if (isSequence) "Corsi Sequence" else "Visual Pattern",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Max Visual Span",
            customMetricValue = if (maxPatternSpan > 0) "$maxPatternSpan tiles" else "—",
        )
    }
}

class PatternRecallPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.PATTERN_RECALL
    override val title = "Pattern Recall"
    override val category = CognitiveCategory.MEMORY
    override val accentColor = MindyColors.MemoryAmber
    override val instructionSummary =
        "Watch glowing amber tiles light up across the 4×4 grid, hold the layout across the brief blank delay, then reproduce it accurately."
    override val modes = listOf(
        GameModeOption("corsi", "Corsi Sequence", "Reproduce the exact tap order after a retention delay."),
        GameModeOption("spatial_block", "Visual Pattern", "Reproduce the simultaneous glowing tile layout."),
    )

    override val defaultWarmupTrials: Int get() = 1

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val dim = if (skillLevel >= 8.0f) 5 else 4
        val rawSpan = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.2f, 3.8f, 5.4f, 7.0f, 8.6f, 10.2f, 12.0f), intArrayOf(3, 4, 5, 6, 7, 8, 9, 10))
        val span = if (modeId == "spatial_block") rawSpan.coerceAtMost((dim * dim) / 2) else rawSpan
        val holdMs = DifficultyCurves.lerpLong(skillLevel, 700L, 1500L)
        val cueMs = if (modeId == "spatial_block") {
            DifficultyCurves.asymptoticDecayMs(skillLevel, 1750L, 680L, 5.5f)
        } else {
            DifficultyCurves.asymptoticDecayMs(skillLevel, 560L, 210L, 5.5f)
        }
        return listOf(
            ParameterStat("Grid", "${dim}×$dim"),
            ParameterStat("Span", "$span tiles"),
            ParameterStat("Cue time", "$cueMs ms"),
            ParameterStat("Hold delay", "${String.format(Locale.US, "%.1f", holdMs / 1000f)}s"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val gap = 3.dp.toPx()
            val cell = (size.minDimension - gap * 3f) / 4f
            val lit = setOf(0, 5, 6, 10, 15)
            for (r in 0..3) {
                for (c in 0..3) {
                    drawRoundRect(
                        color = if ((r * 4 + c) in lit) MindyColors.MemoryAmber else MindyColors.SurfaceElevated,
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
    ): GameController = PatternRecallController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as PatternRecallController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            ObsidianCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                cornerRadius = 22.dp,
                borderColor = MindyColors.MetallicSilver.copy(alpha = 0.35f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (row in 0 until state.gridDim) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(if (state.gridDim >= 5) 7.dp else 10.dp),
                        ) {
                            for (col in 0 until state.gridDim) {
                                val idx = row * state.gridDim + col
                                val tapPos = state.userInput.indexOf(idx)
                                val isWrongOrder = state.isSequenceMode && tapPos >= 0 && state.sequence.getOrNull(tapPos) != idx
                                val isLit = when (state.phase) {
                                    PatternPhase.SHOWING -> if (state.isSequenceMode) state.activeLitCell == idx else idx in state.patternSet
                                    PatternPhase.DELAY -> false
                                    PatternPhase.INPUT -> idx in state.userInput
                                    PatternPhase.FEEDBACK -> idx in state.patternSet || idx in state.userInput
                                }
                                val cellShape = RoundedCornerShape(14.dp)
                                val isHit = state.phase == PatternPhase.FEEDBACK && idx in state.patternSet && idx in state.userInput && !isWrongOrder
                                val isWrongTap = state.phase == PatternPhase.FEEDBACK && idx in state.userInput && (idx !in state.patternSet || isWrongOrder)
                                val bgBrush = when {
                                    isHit -> Brush.verticalGradient(
                                        listOf(lerp(MindyColors.LogicEmerald, Color.White, 0.25f), MindyColors.LogicEmerald),
                                    )
                                    isWrongTap -> Brush.verticalGradient(
                                        listOf(lerp(MindyColors.SignalCoral, Color.White, 0.2f), MindyColors.SignalCoral),
                                    )
                                    state.phase == PatternPhase.FEEDBACK && idx in state.patternSet -> Brush.verticalGradient(
                                        listOf(MindyColors.HyperAmber.copy(alpha = 0.85f), MindyColors.HyperOrange.copy(alpha = 0.7f)),
                                    )
                                    isLit -> Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to MindyColors.HyperGold,
                                            0.52f to MindyColors.HyperAmber,
                                            1.0f to MindyColors.HyperOrange,
                                        ),
                                    )
                                    else -> Brush.verticalGradient(
                                        listOf(MindyColors.AbyssalDeep, MindyColors.AbyssalDeep),
                                    )
                                }
                                val glowColor = when {
                                    isHit -> MindyColors.LogicEmerald
                                    isWrongTap -> MindyColors.SignalCoral
                                    else -> MindyColors.HyperAmber
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                        .then(
                                            if (isLit) {
                                                Modifier.shadow(
                                                    elevation = 12.dp,
                                                    shape = cellShape,
                                                    ambientColor = glowColor,
                                                    spotColor = glowColor,
                                                )
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .clip(cellShape)
                                        .background(bgBrush)
                                        .border(
                                            width = 1.dp,
                                            color = if (isLit) Color.White.copy(alpha = 0.55f) else MindyColors.Hairline,
                                            shape = cellShape,
                                        )
                                        .clickable(enabled = state.phase == PatternPhase.INPUT) { ctrl.tapCell(idx) },
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            EllipticalContactShadow(width = 240.dp, height = 24.dp)
        }
    }
}
