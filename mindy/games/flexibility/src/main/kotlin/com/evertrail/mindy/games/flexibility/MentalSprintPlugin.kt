package com.evertrail.mindy.games.flexibility

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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

private enum class SprintRule(val label: String, val leftLabel: String, val rightLabel: String, val accent: Color) {
    PARITY("PARITY: ODD / EVEN", "ODD", "EVEN", MindyColors.FlexMagenta),
    STROOP("INK COLOR: CYAN / CORAL", "CYAN", "CORAL", MindyColors.SpeedCyan),
    HIGHER("WHICH IS HIGHER?", "LEFT", "RIGHT", MindyColors.MemoryAmber),
    ARROW("FOLLOW ARROW", "← LEFT", "RIGHT →", MindyColors.LogicEmerald),
}

private data class SprintUiState(
    val rule: SprintRule = SprintRule.PARITY,
    val promptText: String = "7",
    val promptColor: Color = MindyColors.TextPrimary,
    val expectedLeft: Boolean = true,
    val isSwitchTrial: Boolean = false,
)

private class MentalSprintController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTrials = 24
    private var currentTrial = 0
    private var trialStartMs = 0L
    private var lastRule: SprintRule? = null
    private var trialsOnCurrentRule = 0
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(SprintUiState())

    override fun start() {
        currentTrial = 0
        lastRule = null
        trialsOnCurrentRule = 0
        trials.clear()
        nextTrial()
    }

    override fun pause() {}
    override fun resume() { trialStartMs = System.currentTimeMillis() }
    override fun stop() { scope.cancel() }

    private fun nextTrial() {
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        val skill = staircase.effectiveSkillLevel
        val activeRules = DifficultyCurves.bandedInt(skill, floatArrayOf(2.2f, 4.2f), intArrayOf(2, 3, 4))
        val pool = SprintRule.entries.take(activeRules)
        val blockLen = DifficultyCurves.bandedInt(skill, floatArrayOf(2.5f, 5.2f, 8.2f), intArrayOf(5, 4, 2, 1))
        val rule = if (lastRule == null || lastRule !in pool) {
            pool.first()
        } else if (trialsOnCurrentRule >= blockLen) {
            pool.filter { it != lastRule }.random()
        } else {
            lastRule!!
        }
        val isSwitch = lastRule != null && rule != lastRule
        if (isSwitch) {
            sensory.onRuleShift()
            trialsOnCurrentRule = 0
        }
        lastRule = rule
        trialsOnCurrentRule++
        currentTrial++

        val nextState = when (rule) {
            SprintRule.PARITY -> {
                val n = Random.nextInt(1, 10)
                SprintUiState(rule, "$n", MindyColors.TextPrimary, n % 2 == 1, isSwitch)
            }
            SprintRule.STROOP -> {
                val inkIsCyan = Random.nextBoolean()
                val word = if (Random.nextBoolean()) "CORAL" else "CYAN"
                SprintUiState(rule, word, if (inkIsCyan) MindyColors.SpeedCyan else MindyColors.SignalCoral, inkIsCyan, isSwitch)
            }
            SprintRule.HIGHER -> {
                val a = Random.nextInt(10, 99)
                var b = Random.nextInt(10, 99)
                while (b == a) b = Random.nextInt(10, 99)
                SprintUiState(rule, "$a   |   $b", MindyColors.TextPrimary, a > b, isSwitch)
            }
            SprintRule.ARROW -> {
                val left = Random.nextBoolean()
                SprintUiState(rule, if (left) "←" else "→", MindyColors.LogicEmerald, left, isSwitch)
            }
        }
        trialStartMs = System.currentTimeMillis()
        uiState.value = nextState
        _hudState.value = GameHudState(
            progressLabel = "Sprint $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = if (isSwitch) "RULE SHIFT → ${rule.label}" else rule.label,
        )
    }

    fun respond(userLeft: Boolean) {
        val state = uiState.value
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - trialStartMs, baselineLatencyMs)
        val correct = userLeft == state.expectedLeft
        if (correct) sensory.onHit() else sensory.onError()
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 2000L, floorMs = 580L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, isSwitchTrial = state.isSwitchTrial, difficultyTier = staircase.currentTier))
        nextTrial()
    }

    private fun finishSession() {
        val mixingCost = TelemetryCalculator.computeSwitchCostMs(trials)
        _summary.value = GameSummary(
            gameId = GameId.MENTAL_SPRINT,
            modeLabel = "4-Rule Micro-Medley",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "Global Mixing Cost",
            customMetricValue = mixingCost?.let { "$it ms" } ?: "—",
        )
    }
}

class MentalSprintPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.MENTAL_SPRINT
    override val title = "Mental Sprint"
    override val category = CognitiveCategory.FLEXIBILITY
    override val accentColor = MindyColors.FlexMagenta
    override val instructionSummary =
        "A rapid 4-rule medley cycling every 4 trials: Parity → Stroop Ink → Higher Number → Arrow Direction. Pivot instantly without losing speed!"
    override val modes = listOf(
        GameModeOption("medley", "4-Rule Gauntlet", "Measures global mixing cost across diverse executive tasks."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val rules = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.2f, 4.2f), intArrayOf(2, 3, 4))
        val block = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.5f, 5.2f, 8.2f), intArrayOf(5, 4, 2, 1))
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 2000L, 580L, 5.5f)
        return listOf(
            ParameterStat("Active rules", "$rules"),
            ParameterStat("Shift every", if (block == 1) "Every trial" else "$block trials"),
            ParameterStat("Target pace", "$pace ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawLine(MindyColors.FlexMagenta, Offset(size.width * 0.14f, size.height * 0.72f), Offset(size.width * 0.45f, size.height * 0.28f), 3.dp.toPx(), cap = StrokeCap.Round)
            drawLine(MindyColors.SpeedCyan, Offset(size.width * 0.45f, size.height * 0.28f), Offset(size.width * 0.86f, size.height * 0.72f), 3.dp.toPx(), cap = StrokeCap.Round)
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = MentalSprintController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as MentalSprintController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            GlowPill(state.rule.label, state.rule.accent, selected = true)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ObsidianCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    cornerRadius = 24.dp,
                    borderColor = state.rule.accent,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(state.rule.accent.copy(alpha = 0.16f), Color.Transparent),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = state.promptText,
                            fontSize = if (state.rule == SprintRule.HIGHER) 44.sp else 64.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = state.promptColor,
                        )
                    }
                }
                EllipticalContactShadow(width = 210.dp, height = 22.dp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                listOf(state.rule.leftLabel to true, state.rule.rightLabel to false).forEach { (lbl, isLeft) ->
                    MachinedTouchPad(
                        accentColor = state.rule.accent,
                        onClick = { ctrl.respond(isLeft) },
                        modifier = Modifier.weight(1f),
                        height = 74.dp,
                        cornerRadius = 20.dp,
                    ) {
                        Text(lbl, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                    }
                }
            }
        }
    }
}
