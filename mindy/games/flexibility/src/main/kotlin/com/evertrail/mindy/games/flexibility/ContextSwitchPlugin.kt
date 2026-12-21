package com.evertrail.mindy.games.flexibility

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.GlowPill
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private enum class ContextRule { PARITY, MAGNITUDE }

private data class ContextUiState(
    val rule: ContextRule = ContextRule.PARITY,
    val digit: Int = 3,
    val isSwitchTrial: Boolean = false,
    val feedbackOk: Boolean? = null,
)

private class ContextSwitchController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTrials = 24
    private val digits = listOf(1, 2, 3, 4, 6, 7, 8, 9) // Excludes 5 for crisp magnitude split
    private val congruentDigits = listOf(1, 3, 6, 8)
    private val incongruentDigits = listOf(2, 4, 7, 9)
    private var currentTrial = 0
    private var currentRule = ContextRule.PARITY
    private var trialStartMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(ContextUiState())

    override fun start() {
        currentTrial = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        currentRule = ContextRule.PARITY
        nextTrial(first = true)
    }

    override fun pause() {
        if (isPaused || finished) return
        isPaused = true
        pauseStartMs = System.currentTimeMillis()
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        if (pauseStartMs > 0L) {
            pausedAccumMs += (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L)
            pauseStartMs = 0L
        }
    }

    override fun stop() {
        finished = true
        scope.cancel()
    }

    private fun nextTrial(first: Boolean = false) {
        if (finished) return
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        currentTrial++
        val skill = staircase.effectiveSkillLevel
        val switchProb = DifficultyCurves.asymptoticApproach(skill, start = 0.22f, ceiling = 0.68f, halfLifeLevels = 5.5f)
        val shouldSwitch = !first && Random.nextFloat() < switchProb
        if (shouldSwitch) {
            currentRule = if (currentRule == ContextRule.PARITY) ContextRule.MAGNITUDE else ContextRule.PARITY
        }
        val incongruentBias = DifficultyCurves.asymptoticApproach(skill, start = 0.50f, ceiling = 0.88f, halfLifeLevels = 5.0f)
        val digit = if (Random.nextFloat() < incongruentBias) incongruentDigits.random() else congruentDigits.random()
        pausedAccumMs = 0L
        trialStartMs = System.currentTimeMillis()
        uiState.value = ContextUiState(
            rule = currentRule,
            digit = digit,
            isSwitchTrial = shouldSwitch,
            feedbackOk = uiState.value.feedbackOk,
        )
        _hudState.value = GameHudState(
            progressLabel = "Trial $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = if (currentRule == ContextRule.PARITY) "PARITY: Odd or Even?" else "MAGNITUDE: Low (<5) or High (>5)?",
        )
    }

    /** answerLeft = true for ODD / LOW (<5); false for EVEN / HIGH (>5). */
    fun respond(answerLeft: Boolean) {
        if (isPaused || finished) return
        val state = uiState.value
        val rawRt = (System.currentTimeMillis() - trialStartMs - pausedAccumMs).coerceAtLeast(80L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val expectedLeft = when (state.rule) {
            ContextRule.PARITY -> state.digit % 2 == 1
            ContextRule.MAGNITUDE -> state.digit < 5
        }
        val correct = answerLeft == expectedLeft
        if (correct) sensory.onHit() else sensory.onError()

        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 1900L, floorMs = 560L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(
            TrialEvent(
                isCorrect = correct,
                reactionTimeMs = rt,
                isSwitchTrial = state.isSwitchTrial,
                difficultyTier = preTier,
            )
        )
        uiState.value = state.copy(feedbackOk = correct)
        nextTrial()
    }

    private fun finishSession() {
        finished = true
        val switchCost = TelemetryCalculator.computeSwitchCostMs(trials)
        _summary.value = GameSummary(
            gameId = GameId.CONTEXT_SWITCH,
            modeLabel = "Cued Switch",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Measured Switch Cost",
            customMetricValue = switchCost?.let { "$it ms" } ?: "—",
        )
    }
}

class ContextSwitchPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.CONTEXT_SWITCH
    override val title = "Context Switch"
    override val category = CognitiveCategory.FLEXIBILITY
    override val accentColor = MindyColors.FlexMagenta
    override val instructionSummary =
        "The glowing border color switches your active rule on the fly: MAGENTA = Odd/Even (Parity), CYAN = Less/Greater than 5 (Magnitude)."
    override val modes = listOf(
        GameModeOption("standard", "Cued Switch", "Measures exact reactive switch cost (ms) between rules."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val switchPct = (DifficultyCurves.asymptoticApproach(skillLevel, 0.22f, 0.68f, 5.5f) * 100f).roundToInt()
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 1900L, 560L, 5.5f)
        return listOf(
            ParameterStat("Switch rate", "$switchPct%"),
            ParameterStat("Target pace", "$pace ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(MindyColors.FlexMagenta, size.minDimension * 0.38f, c, style = Stroke(3.dp.toPx()))
            drawCircle(MindyColors.SpeedCyan, size.minDimension * 0.22f, c, style = Stroke(3.dp.toPx()))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = ContextSwitchController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as ContextSwitchController
        val state by ctrl.uiState.collectAsState()
        val cueColor = if (state.rule == ContextRule.PARITY) MindyColors.FlexMagenta else MindyColors.SpeedCyan

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            GlowPill(
                text = if (state.rule == ContextRule.PARITY) "RULE: PARITY (ODD / EVEN)" else "RULE: MAGNITUDE (< 5 / > 5)",
                accentColor = cueColor,
                selected = true,
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ObsidianCard(
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .height(228.dp),
                    cornerRadius = 28.dp,
                    borderColor = cueColor,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(cueColor.copy(alpha = 0.22f), Color.Transparent),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = state.digit.toString(),
                            fontSize = 96.sp,
                            fontWeight = FontWeight.Bold,
                            color = MindyColors.TextPrimary,
                        )
                    }
                }
                EllipticalContactShadow(width = 180.dp, height = 22.dp)
                val fb = state.feedbackOk
                if (fb != null) {
                    Text(
                        text = if (fb) "CORRECT" else "MISSED",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (fb) MindyColors.LogicEmerald else MindyColors.SignalCoral,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val leftText = if (state.rule == ContextRule.PARITY) "ODD" else "LOW (< 5)"
                val rightText = if (state.rule == ContextRule.PARITY) "EVEN" else "HIGH (> 5)"
                MachinedTouchPad(
                    accentColor = cueColor,
                    onClick = { ctrl.respond(answerLeft = true) },
                    modifier = Modifier.weight(1f),
                    height = 84.dp,
                ) {
                    Text(
                        text = leftText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MindyColors.TextPrimary,
                    )
                }
                MachinedTouchPad(
                    accentColor = cueColor,
                    onClick = { ctrl.respond(answerLeft = false) },
                    modifier = Modifier.weight(1f),
                    height = 84.dp,
                ) {
                    Text(
                        text = rightText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MindyColors.TextPrimary,
                    )
                }
            }
        }
    }
}
