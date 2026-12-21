package com.evertrail.mindy.games.memory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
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

private enum class MatrixPhase { ENCODE, MASK, RECALL, FEEDBACK }

private data class MemoryMatrixState(
    val gridDim: Int = 4,
    val phase: MatrixPhase = MatrixPhase.ENCODE,
    val targets: Set<Int> = emptySet(),
    val decoys: Set<Int> = emptySet(),
    val selected: Set<Int> = emptySet(),
    val trial: Int = 1,
    val totalTrials: Int = 10,
    val encodeSecondsLeft: Float = 1.6f,
    val spanCount: Int = 4,
    val gatingActive: Boolean = false,
    val lastCorrect: Boolean? = null,
)

private class MemoryMatrixController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTrials = 10
    private val trials = mutableListOf<TrialEvent>()
    private var paused = false
    private var finished = false
    private var trialJob: Job? = null
    private var recallStartMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var peakRecalledSpan = 0

    private val _state = MutableStateFlow(MemoryMatrixState(totalTrials = totalTrials))
    val state: StateFlow<MemoryMatrixState> = _state.asStateFlow()

    private val _hudState = MutableStateFlow(GameHudState(progressLabel = "Trial 1 / $totalTrials", currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    override fun start() {
        paused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        peakRecalledSpan = 0
        trials.clear()
        runTrial(1)
    }

    override fun pause() {
        if (paused || finished) return
        paused = true
        pauseStartMs = System.currentTimeMillis()
    }

    override fun resume() {
        if (!paused || finished) return
        paused = false
        if (pauseStartMs > 0L) {
            if (_state.value.phase == MatrixPhase.RECALL) {
                pausedAccumMs += (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L)
            }
            pauseStartMs = 0L
        }
    }

    override fun stop() {
        finished = true
        trialJob?.cancel()
        scope.cancel()
    }

    private fun runTrial(trialNum: Int) {
        trialJob?.cancel()
        val skill = staircase.effectiveSkillLevel
        val dim = DifficultyCurves.bandedInt(skill, floatArrayOf(2.8f, 5.2f, 8.0f), intArrayOf(3, 4, 5, 6))
        val cellCount = dim * dim
        val span = DifficultyCurves.bandedInt(
            skill,
            floatArrayOf(2.0f, 3.3f, 4.6f, 6.0f, 7.4f, 8.8f, 10.2f, 12.0f),
            intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11),
        ).coerceIn(3, cellCount / 2)
        val useDecoys = modeId == "gating" || skill >= 3.0f
        val decoyCount = if (useDecoys) {
            DifficultyCurves.bandedInt(skill, floatArrayOf(4.0f, 7.0f, 10.0f), intArrayOf(1, 2, 3, 4))
        } else {
            0
        }

        val shuffled = (0 until cellCount).shuffled()
        val targets = shuffled.take(span).toSet()
        val decoys = shuffled.drop(span).take(decoyCount).toSet()
        val encodeMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 2200L, floorMs = 750L, halfLifeLevels = 5.5f)

        _state.value = MemoryMatrixState(
            gridDim = dim,
            phase = MatrixPhase.ENCODE,
            targets = targets,
            decoys = decoys,
            selected = emptySet(),
            trial = trialNum,
            totalTrials = totalTrials,
            encodeSecondsLeft = encodeMs / 1000f,
            spanCount = span,
            gatingActive = decoyCount > 0,
        )
        pushHud(trialNum)

        trialJob = scope.launch {
            var remaining = encodeMs
            while (remaining > 0L && !finished) {
                delay(100L)
                if (!paused) {
                    remaining = (remaining - 100L).coerceAtLeast(0L)
                    _state.value = _state.value.copy(encodeSecondsLeft = remaining / 1000f)
                }
            }
            if (finished) return@launch

            _state.value = _state.value.copy(phase = MatrixPhase.MASK)
            var maskLeft = 360L
            while (maskLeft > 0L && !finished) {
                delay(60L)
                if (!paused) maskLeft = (maskLeft - 60L).coerceAtLeast(0L)
            }
            if (finished) return@launch

            pausedAccumMs = 0L
            recallStartMs = System.currentTimeMillis()
            _state.value = _state.value.copy(phase = MatrixPhase.RECALL)
        }
    }

    fun onTileTap(idx: Int) {
        if (paused || finished) return
        val cur = _state.value
        if (cur.phase != MatrixPhase.RECALL) return
        if (idx in cur.selected) return

        val nextSelected = cur.selected + idx
        if (idx in cur.decoys || idx !in cur.targets) {
            sensory.onError()
            completeTrial(correct = false, selected = nextSelected, isLure = idx in cur.decoys)
            return
        }

        sensory.onHit()
        if (nextSelected.size >= cur.targets.size) {
            completeTrial(correct = true, selected = nextSelected, isLure = false)
        } else {
            _state.value = cur.copy(selected = nextSelected)
        }
    }

    private fun completeTrial(correct: Boolean, selected: Set<Int>, isLure: Boolean) {
        val now = System.currentTimeMillis()
        val rawRt = (now - recallStartMs - pausedAccumMs).coerceAtLeast(120L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val cur = _state.value
        if (correct && cur.spanCount > peakRecalledSpan) {
            peakRecalledSpan = cur.spanCount
        }
        val preTier = staircase.currentTier
        staircase.recordTrial(correct)
        trials.add(
            TrialEvent(
                isCorrect = correct,
                reactionTimeMs = rt,
                isLureTrial = isLure,
                difficultyTier = preTier,
                timestampMs = now,
            ),
        )
        _state.value = cur.copy(
            phase = MatrixPhase.FEEDBACK,
            selected = selected,
            lastCorrect = correct,
        )
        pushHud(cur.trial)

        trialJob?.cancel()
        trialJob = scope.launch {
            var fbLeft = 700L
            while (fbLeft > 0L && !finished) {
                delay(70L)
                if (!paused) fbLeft = (fbLeft - 70L).coerceAtLeast(0L)
            }
            if (finished) return@launch
            if (cur.trial >= totalTrials) {
                finishSession()
            } else {
                runTrial(cur.trial + 1)
            }
        }
    }

    private fun pushHud(trialNum: Int) {
        _hudState.value = GameHudState(
            progressLabel = "Trial $trialNum / $totalTrials",
            progressFraction = ((trialNum - 1).toFloat() / totalTrials).coerceIn(0f, 1f),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
        )
    }

    private fun finishSession() {
        finished = true
        val median = TelemetryCalculator.medianReactionTimeMs(trials)
        val acc = staircase.overallAccuracy
        _hudState.value = GameHudState(
            progressLabel = "Complete",
            progressFraction = 1f,
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = (acc * 100f).roundToInt(),
            isFinished = true,
        )
        _summary.value = GameSummary(
            gameId = GameId.MEMORY_MATRIX,
            modeLabel = if (modeId == "gating") "DLPFC Gating" else "Adaptive Matrix",
            accuracy = acc,
            medianRtMs = median,
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "PEAK SPAN",
            customMetricValue = if (peakRecalledSpan > 0) "$peakRecalledSpan tiles" else "—",
        )
    }
}

class MemoryMatrixPlugin @Inject constructor() : BrainGamePlugin {
    override val id: GameId = GameId.MEMORY_MATRIX
    override val title: String = "Memory Matrix"
    override val category: CognitiveCategory = CognitiveCategory.MEMORY
    override val accentColor: Color = MindyColors.MemoryViolet
    override val instructionSummary: String =
        "Encode the simultaneous constellation of violet tiles before they vanish, ignore any coral decoy markers, and tap the exact pattern from memory."
    override val modes: List<GameModeOption> = listOf(
        GameModeOption("standard", "Adaptive Matrix", "Scales from 3×3 to 6×6 with DLPFC decoys at higher tiers."),
        GameModeOption("gating", "DLPFC Gating", "Always includes coral decoy tiles to train selective encoding."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val dim = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.8f, 5.2f, 8.0f), intArrayOf(3, 4, 5, 6))
        val span = DifficultyCurves.bandedInt(
            skillLevel,
            floatArrayOf(2.0f, 3.3f, 4.6f, 6.0f, 7.4f, 8.8f, 10.2f, 12.0f),
            intArrayOf(3, 4, 5, 6, 7, 8, 9, 10, 11),
        ).coerceIn(3, (dim * dim) / 2)
        val useDecoys = modeId == "gating" || skillLevel >= 3.0f
        val decoyCount = if (useDecoys) {
            DifficultyCurves.bandedInt(skillLevel, floatArrayOf(4.0f, 7.0f, 10.0f), intArrayOf(1, 2, 3, 4))
        } else {
            0
        }
        val encodeMs = DifficultyCurves.asymptoticDecayMs(skillLevel, 2200L, 750L, 5.5f)
        return listOf(
            ParameterStat("Grid", "${dim}×$dim"),
            ParameterStat("Span", "$span tiles"),
            ParameterStat("Decoys", if (decoyCount > 0) "$decoyCount" else "Off"),
            ParameterStat("Encode", "$encodeMs ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val step = size.minDimension / 3.4f
            val pad = (size.minDimension - step * 3) / 2f
            val lit = setOf(0, 4, 5, 7)
            for (r in 0..2) {
                for (c in 0..2) {
                    val idx = r * 3 + c
                    drawRoundRect(
                        color = if (idx in lit) accentColor else accentColor.copy(alpha = 0.25f),
                        topLeft = Offset(pad + c * step + 1.dp.toPx(), pad + r * step + 1.dp.toPx()),
                        size = Size(step - 2.dp.toPx(), step - 2.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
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
    ): GameController = MemoryMatrixController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as MemoryMatrixController
        val state by ctrl.state.collectAsState()
        val palette = LocalMindyPalette.current

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(6.dp))

            // Phase Status Pill
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val (dotColor, statusText) = when (state.phase) {
                    MatrixPhase.ENCODE -> palette.memoryViolet to "ENCODE PATTERN · ${String.format(Locale.US, "%.1f", state.encodeSecondsLeft)}s"
                    MatrixPhase.MASK -> palette.textMuted to "HOLD PATTERN"
                    MatrixPhase.RECALL -> palette.memoryViolet to "RECALL · ${state.selected.size} / ${state.targets.size}"
                    MatrixPhase.FEEDBACK -> {
                        if (state.lastCorrect == true) palette.flexEmerald to "EXACT MATCH"
                        else palette.signalCoral to "PATTERN MISMATCH"
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        Text(
                            text = statusText,
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            letterSpacing = 0.7.sp,
                            color = palette.textPrimary,
                        )
                    }
                }
                Text(
                    text = if (state.gatingActive) {
                        "Remember violet tiles · Ignore coral decoys"
                    } else {
                        "Memorize the highlighted tile positions"
                    },
                    fontFamily = MindyBodyFont,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )
            }

            // Centered Square Matrix
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (r in 0 until state.gridDim) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (c in 0 until state.gridDim) {
                            val idx = r * state.gridDim + c
                            val isTarget = idx in state.targets
                            val isDecoy = idx in state.decoys
                            val isSelected = idx in state.selected

                            val showTarget = (state.phase == MatrixPhase.ENCODE && isTarget) ||
                                (state.phase == MatrixPhase.RECALL && isSelected && isTarget) ||
                                (state.phase == MatrixPhase.FEEDBACK && isTarget)
                            val showDecoy = state.phase == MatrixPhase.ENCODE && isDecoy
                            val showWrong = (state.phase == MatrixPhase.FEEDBACK && isSelected && !isTarget)

                            val bg = when {
                                showWrong -> palette.signalCoral.copy(alpha = 0.22f)
                                showTarget -> palette.memoryViolet.copy(alpha = 0.24f)
                                showDecoy -> palette.signalCoral.copy(alpha = 0.08f)
                                else -> palette.surfaceCard
                            }
                            val border = when {
                                showWrong -> palette.signalCoral
                                showTarget -> palette.memoryViolet
                                showDecoy -> palette.signalCoral.copy(alpha = 0.7f)
                                else -> palette.hairline
                            }
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { ctrl.onTileTap(idx) },
                                shape = RoundedCornerShape(14.dp),
                                color = bg,
                                border = BorderStroke(if (showTarget || showDecoy || showWrong) 1.5.dp else 1.dp, border),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (showTarget) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(palette.memoryViolet),
                                        )
                                    } else if (showDecoy || showWrong) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = null,
                                            tint = palette.signalCoral,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Minimal Footer
            Text(
                text = "Span ${state.spanCount} tiles · ${if (state.gatingActive) "DLPFC Gating Active" else "${state.gridDim}×${state.gridDim} Matrix"}",
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = palette.textMuted,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}
