package com.evertrail.mindy.games.focus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.MindyPrimaryButton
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
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private data class GlitchUiState(
    val gridCols: Int = 3,
    val gridRows: Int = 3,
    val glitchIndex: Int? = null, // null == Clean-Sweep board!
    val timeSec: Float = 0f,
    val phaseOffsetRad: Float = 1.6f,
    val selectedIndex: Int? = null,
    val lastCorrect: Boolean? = null,
    val isLocked: Boolean = false,
)

private class GlitchSenseController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalBoards = 12
    private var currentBoard = 0
    private var boardStartMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private var job: Job? = null
    private var hits = 0
    private var falseAlarms = 0
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(GlitchUiState())

    override fun start() {
        currentBoard = 0
        hits = 0
        falseAlarms = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        nextBoard()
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
        if (uiState.value.isLocked) {
            nextBoard()
        } else {
            pausedAccumMs += delta
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    fun stepFrame(dtSec: Float) {
        if (isPaused) return
        uiState.value = uiState.value.copy(timeSec = uiState.value.timeSec + dtSec.coerceIn(0f, 0.05f))
    }

    private fun nextBoard() {
        if (isPaused || finished) return
        if (currentBoard >= totalBoards) {
            finishSession()
            return
        }
        currentBoard++
        val skill = staircase.effectiveSkillLevel
        val rows = DifficultyCurves.bandedInt(skill, floatArrayOf(3.8f, 8.0f), intArrayOf(3, 4, 5))
        val totalCells = 3 * rows
        val cleanProb = DifficultyCurves.asymptoticApproach(skill, start = 0.15f, ceiling = 0.30f, halfLifeLevels = 6.0f)
        val isClean = currentBoard > 1 && Random.nextFloat() < cleanProb
        val glitch = if (isClean) null else Random.nextInt(totalCells)
        val offsetRad = DifficultyCurves.asymptoticApproach(skill, start = 2.1f, ceiling = 0.30f, halfLifeLevels = 5.0f)

        pausedAccumMs = 0L
        boardStartMs = System.currentTimeMillis()
        uiState.value = GlitchUiState(
            gridCols = 3,
            gridRows = rows,
            glitchIndex = glitch,
            timeSec = uiState.value.timeSec,
            phaseOffsetRad = offsetRad,
        )
        updateHud("Tap the out-of-phase waveform — or ALL CLEAR")
    }

    fun selectCell(index: Int) {
        val state = uiState.value
        if (state.isLocked || isPaused) return
        val correct = state.glitchIndex == index
        if (!correct && state.glitchIndex == null) falseAlarms++
        if (correct) hits++
        recordOutcome(correct, selected = index)
    }

    fun selectAllClear() {
        val state = uiState.value
        if (state.isLocked || isPaused) return
        val correct = state.glitchIndex == null
        if (correct) hits++
        recordOutcome(correct, selected = -1)
    }

    private fun recordOutcome(correct: Boolean, selected: Int) {
        if (isPaused || finished) return
        val rawRt = (System.currentTimeMillis() - boardStartMs - pausedAccumMs).coerceAtLeast(100L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        if (correct) sensory.onHit() else sensory.onError()
        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 3400L, floorMs = 1100L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(
            TrialEvent(
                isCorrect = correct,
                reactionTimeMs = rt,
                isLureTrial = uiState.value.glitchIndex == null,
                difficultyTier = preTier,
            )
        )
        uiState.value = uiState.value.copy(selectedIndex = selected, lastCorrect = correct, isLocked = true)
        updateHud(
            when {
                correct && uiState.value.glitchIndex == null -> "Clean sweep confirmed!"
                correct -> "Glitch isolated!"
                uiState.value.glitchIndex == null -> "False alarm — board was clean"
                else -> "Missed the phase glitch"
            }
        )
        job?.cancel()
        job = scope.launch {
            delay(750L)
            if (isPaused || finished) return@launch
            nextBoard()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Sweep $currentBoard / $totalBoards",
            progressFraction = (currentBoard - 1).coerceAtLeast(0).toFloat() / totalBoards.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.GLITCH_SENSE,
            modeLabel = "d' Telemetry Matrix",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "False Alarms",
            customMetricValue = "$falseAlarms",
        )
    }
}

class GlitchSensePlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.GLITCH_SENSE
    override val title = "Glitch Sense"
    override val category = CognitiveCategory.FOCUS
    override val accentColor = MindyColors.FocusViolet
    override val instructionSummary =
        "Every live telemetry waveform oscillates in exact phase — except one subtle glitch. Tap it fast, or tap ALL CLEAR on clean sweeps."
    override val modes = listOf(
        GameModeOption("dprime", "d' Telemetry Matrix", "Adaptive phase-glitch matrix with Clean-Sweep false-alarm checks."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val rows = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(3.8f, 8.0f), intArrayOf(3, 4, 5))
        val phaseDeg = (DifficultyCurves.asymptoticApproach(skillLevel, 2.1f, 0.30f, 5.0f) * 57.3f).roundToInt()
        return listOf(
            ParameterStat("Signals", "${rows * 3}"),
            ParameterStat("Phase shift", "${phaseDeg}°"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val midY = size.height / 2f
            for (i in 0 until 14) {
                val x1 = size.width * (i / 14f)
                val x2 = size.width * ((i + 1) / 14f)
                val y1 = midY + sin(i * 0.6f) * size.height * 0.25f
                val y2 = midY + sin((i + 1) * 0.6f) * size.height * 0.25f
                val col = if (i in 6..8) MindyColors.SignalCoral else MindyColors.FocusViolet
                drawLine(col, Offset(x1, y1), Offset(x2, y2), 2.5.dp.toPx(), cap = StrokeCap.Round)
            }
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = GlitchSenseController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as GlitchSenseController
        val state by ctrl.uiState.collectAsState()

        LaunchedEffect(ctrl) {
            var last = 0L
            while (true) {
                withFrameNanos { nanos ->
                    if (last != 0L) ctrl.stepFrame((nanos - last) / 1_000_000_000f)
                    last = nanos
                }
            }
        }

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            ObsidianCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                cornerRadius = 22.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(if (state.gridRows >= 5) 8.dp else 10.dp),
                ) {
                    for (r in 0 until state.gridRows) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (c in 0 until state.gridCols) {
                                val idx = r * state.gridCols + c
                                val isGlitch = state.glitchIndex == idx
                                val isPicked = state.selectedIndex == idx
                                val isRevealed = state.isLocked && (isGlitch || isPicked)
                                val padAccent = when {
                                    state.isLocked && isGlitch -> MindyColors.LogicEmerald
                                    state.isLocked && isPicked && !isGlitch -> MindyColors.SignalCoral
                                    else -> MindyColors.MetallicSilver.copy(alpha = 0.45f)
                                }
                                MachinedTouchPad(
                                    accentColor = padAccent,
                                    onClick = { ctrl.selectCell(idx) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    height = 56.dp,
                                    active = isRevealed,
                                    cornerRadius = 16.dp,
                                ) {
                                    Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                                        val midY = size.height / 2f
                                        val phase = if (isGlitch) state.phaseOffsetRad else 0f
                                        val segs = 14
                                        for (i in 0 until segs) {
                                            val t1 = i.toFloat() / segs
                                            val t2 = (i + 1).toFloat() / segs
                                            val y1 = midY + sin((t1 * 2f * PI + state.timeSec * 4.5f + phase).toDouble()).toFloat() * (size.height * 0.34f)
                                            val y2 = midY + sin((t2 * 2f * PI + state.timeSec * 4.5f + phase).toDouble()).toFloat() * (size.height * 0.34f)
                                            val waveColor = if (state.isLocked && isGlitch) MindyColors.SignalCoral else MindyColors.FocusViolet
                                            drawLine(
                                                color = waveColor,
                                                start = Offset(size.width * t1, y1),
                                                end = Offset(size.width * t2, y2),
                                                strokeWidth = 2.5.dp.toPx(),
                                                cap = StrokeCap.Round,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            EllipticalContactShadow(width = 220.dp, height = 22.dp)
            Spacer(Modifier.height(10.dp))
            MindyPrimaryButton(
                text = "ALL CLEAR (NO GLITCH)",
                accentColor = MindyColors.FocusViolet,
                useHyperAmberGradient = true,
                height = 52.dp,
                enabled = !state.isLocked,
                onClick = { ctrl.selectAllClear() },
            )
        }
    }
}
