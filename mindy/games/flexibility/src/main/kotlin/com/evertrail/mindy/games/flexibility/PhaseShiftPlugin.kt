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
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private data class PhaseStimulus(val isCurved: Boolean, val isMultiple: Boolean)

private data class PhaseShiftUiState(
    val isTopArena: Boolean = true, // Top = SHAPE (Curved/Angular), Bottom = COUNT (1 / Many)
    val stimulus: PhaseStimulus = PhaseStimulus(true, false),
    val runStep: Int = 1, // 1 or 2 inside A-A-B-B run
    val lastCorrect: Boolean? = null,
)

private class PhaseShiftController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTrials = 24
    private var runLen = 3
    private var stepInRun = 0
    private var topArenaActive = true
    private var trialStartMs = 0L
    private var repeatAnchorIndices: Set<Int> = emptySet()
    private var paused = false
    private var finished = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(PhaseShiftUiState())

    private var currentTrial = 0
    override fun start() {
        currentTrial = 0
        runLen = DifficultyCurves.bandedInt(staircase.effectiveSkillLevel, floatArrayOf(2.8f, 6.8f), intArrayOf(3, 2, 1))
        stepInRun = 0
        topArenaActive = true
        paused = false
        finished = false
        // Guarantee at least 5 repeat probes even at runLen=1 so Proactive Switch Cost never starves
        repeatAnchorIndices = (2..totalTrials).shuffled().take(5).toSet()
        trials.clear()
        nextTrial()
    }

    override fun pause() { paused = true }
    override fun resume() {
        if (finished) return
        paused = false
        trialStartMs = System.currentTimeMillis()
    }
    override fun stop() {
        finished = true
        scope.cancel()
    }

    private fun nextTrial() {
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        val skill = staircase.effectiveSkillLevel
        val activeRunLen = DifficultyCurves.bandedInt(skill, floatArrayOf(2.8f, 6.8f), intArrayOf(3, 2, 1))
        val nextNum = currentTrial + 1
        val forceRepeat = runLen == 1 && nextNum in repeatAnchorIndices
        val isSwitch: Boolean
        if (currentTrial > 0 && stepInRun >= runLen && !forceRepeat) {
            topArenaActive = !topArenaActive
            runLen = activeRunLen
            stepInRun = 0
            isSwitch = true
        } else {
            isSwitch = false
        }
        stepInRun++
        val isTop = topArenaActive
        val runStep = stepInRun
        currentTrial++
        trialStartMs = System.currentTimeMillis()
        uiState.value = PhaseShiftUiState(
            isTopArena = isTop,
            stimulus = PhaseStimulus(isCurved = Random.nextBoolean(), isMultiple = Random.nextBoolean()),
            runStep = if (isSwitch) 1 else runStep.coerceAtLeast(2).let { if (currentTrial == 1) 1 else it },
            lastCorrect = uiState.value.lastCorrect,
        )
        _hudState.value = GameHudState(
            progressLabel = "Run ${if (isTop) "SHAPE" else "COUNT"} ${stepInRun.coerceAtMost(runLen)}/$runLen  •  $currentTrial/$totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = if (isTop) "TOP: Curved or Angular?" else "BOTTOM: Single or Multiple?",
        )
    }

    fun respond(answerLeft: Boolean) {
        if (paused || finished) return
        val state = uiState.value
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - trialStartMs, baselineLatencyMs)
        val isSwitch = state.runStep == 1 && currentTrial > 1
        val expectedLeft = if (state.isTopArena) state.stimulus.isCurved else !state.stimulus.isMultiple
        val correct = answerLeft == expectedLeft
        if (correct) sensory.onHit() else sensory.onError()
        val tierBefore = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 1800L, floorMs = 540L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(
            TrialEvent(
                isCorrect = correct,
                reactionTimeMs = rt,
                isSwitchTrial = isSwitch,
                difficultyTier = tierBefore,
            )
        )
        uiState.value = state.copy(lastCorrect = correct)
        nextTrial()
    }

    private fun finishSession() {
        finished = true
        val switchCost = TelemetryCalculator.computeSwitchCostMs(trials)
        val cadence = when (runLen) {
            3 -> "A-A-A-B-B-B"
            2 -> "A-A-B-B"
            else -> "A-B-A-B"
        }
        _summary.value = GameSummary(
            gameId = GameId.PHASE_SHIFT,
            modeLabel = "Alternating Runs ($cadence)",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Proactive Switch Cost",
            customMetricValue = switchCost?.let { "$it ms" } ?: "—",
        )
    }
}

class PhaseShiftPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.PHASE_SHIFT
    override val title = "Phase Shift"
    override val category = CognitiveCategory.FLEXIBILITY
    override val accentColor = MindyColors.FlexMagenta
    override val instructionSummary =
        "The task alternates between TOP (SHAPE: Curved / Angular) and BOTTOM (COUNT: 1 / Many), tightening cadence from A-A-A-B-B-B down to A-B-A-B as you climb."
    override val modes = listOf(
        GameModeOption("aabb", "Rogers & Monsell Runs", "Adapts run cadence from A-A-A-B-B-B → A-A-B-B → A-B-A-B."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val len = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.8f, 6.8f), intArrayOf(3, 2, 1))
        val cadence = when (len) {
            3 -> "A-A-A-B-B-B"
            2 -> "A-A-B-B"
            else -> "A-B-A-B"
        }
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 1800L, 540L, 5.5f)
        return listOf(
            ParameterStat("Run cadence", cadence),
            ParameterStat("Target pace", "$pace ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawRect(MindyColors.FlexMagenta.copy(alpha = 0.7f), Offset(0f, size.height * 0.14f), Size(size.width, size.height * 0.3f))
            drawRect(MindyColors.Hairline, Offset(0f, size.height * 0.56f), Size(size.width, size.height * 0.3f))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = PhaseShiftController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as PhaseShiftController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Top Arena: SHAPE
                ArenaBox(
                    label = "TOP • SHAPE RULE (Curved / Angular)",
                    active = state.isTopArena,
                    accentColor = MindyColors.FlexMagenta,
                    stimulus = state.stimulus,
                    modifier = Modifier.weight(1f),
                )
                // Bottom Arena: COUNT
                ArenaBox(
                    label = "BOTTOM • COUNT RULE (1 / Many)",
                    active = !state.isTopArena,
                    accentColor = MindyColors.SpeedCyan,
                    stimulus = state.stimulus,
                    modifier = Modifier.weight(1f),
                )
                EllipticalContactShadow(width = 200.dp, height = 18.dp)
            }

            val btnColor = if (state.isTopArena) MindyColors.FlexMagenta else MindyColors.SpeedCyan
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MachinedTouchPad(
                    accentColor = btnColor,
                    onClick = { ctrl.respond(answerLeft = true) },
                    modifier = Modifier.weight(1f),
                    height = 72.dp,
                    cornerRadius = 20.dp,
                ) {
                    Text(if (state.isTopArena) "CURVED" else "SINGLE (1)", fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                }
                MachinedTouchPad(
                    accentColor = btnColor,
                    onClick = { ctrl.respond(answerLeft = false) },
                    modifier = Modifier.weight(1f),
                    height = 72.dp,
                    cornerRadius = 20.dp,
                ) {
                    Text(if (state.isTopArena) "ANGULAR" else "MANY (3)", fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun ArenaBox(
    label: String,
    active: Boolean,
    accentColor: Color,
    stimulus: PhaseStimulus,
    modifier: Modifier = Modifier,
) {
    ObsidianCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        borderColor = if (active) accentColor else MindyColors.Hairline,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (active) {
                        Modifier.background(
                            Brush.radialGradient(
                                colors = listOf(accentColor.copy(alpha = 0.14f), Color.Transparent),
                            ),
                        )
                    } else {
                        Modifier
                    },
                )
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) accentColor else MindyColors.TextMuted,
            )
            if (active) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    val count = if (stimulus.isMultiple) 3 else 1
                    repeat(count) {
                        Canvas(modifier = Modifier.size(44.dp)) {
                            if (stimulus.isCurved) {
                                drawCircle(accentColor, size.minDimension * 0.42f, style = Stroke(4.dp.toPx()))
                            } else {
                                val w = size.width
                                val h = size.height
                                val p = Path().apply {
                                    moveTo(w / 2f, h * 0.08f)
                                    lineTo(w * 0.92f, h * 0.88f)
                                    lineTo(w * 0.08f, h * 0.88f)
                                    close()
                                }
                                drawPath(p, accentColor, style = Stroke(4.dp.toPx()))
                            }
                        }
                    }
                }
            }
            Box(Modifier.height(8.dp))
        }
    }
}
