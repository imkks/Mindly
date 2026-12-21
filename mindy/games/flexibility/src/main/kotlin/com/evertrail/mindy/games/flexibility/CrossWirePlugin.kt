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

private data class CrossWireUiState(
    val arrowPointsLeft: Boolean = true,
    val shownOnLeftSide: Boolean = false,
    val isMirrorMode: Boolean = false, // Coral ring = tap OPPOSITE of arrow!
    val lastCorrect: Boolean? = null,
)

private class CrossWireController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTrials = 24
    private var currentTrial = 0
    private var baselineIndices: Set<Int> = emptySet()
    private var trialStartMs = 0L
    private var paused = false
    private var finished = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(CrossWireUiState())

    override fun start() {
        currentTrial = 0
        paused = false
        finished = false
        trials.clear()
        // Guarantee at least 4 non-conflict baseline trials so Spatial Conflict Cost never starves
        baselineIndices = (1..totalTrials).shuffled().take(4).toSet()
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
        currentTrial++
        val skill = staircase.effectiveSkillLevel
        val arrowLeft = Random.nextBoolean()
        val forceBaseline = currentTrial in baselineIndices
        val simonProb = DifficultyCurves.asymptoticApproach(skill, start = 0.35f, ceiling = 0.85f, halfLifeLevels = 5.5f)
        val mirrorProb = DifficultyCurves.asymptoticApproach(skill, start = 0.18f, ceiling = 0.72f, halfLifeLevels = 5.5f)
        val mirror = !forceBaseline && Random.nextFloat() < mirrorProb
        // Clash spatial side against expectedLeft (NOT arrowLeft) so Mirror + Simon compound properly!
        val expectedLeft = if (mirror) !arrowLeft else arrowLeft
        val shownLeft = if (!forceBaseline && Random.nextFloat() < simonProb) !expectedLeft else expectedLeft
        trialStartMs = System.currentTimeMillis()
        uiState.value = CrossWireUiState(arrowLeft, shownLeft, mirror, uiState.value.lastCorrect)
        _hudState.value = GameHudState(
            progressLabel = "Signal $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = if (mirror) "CORAL: Tap OPPOSITE of arrow!" else "MAGENTA: Follow arrow direction",
        )
    }

    fun respond(userTappedLeft: Boolean) {
        if (paused || finished) return
        val state = uiState.value
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - trialStartMs, baselineLatencyMs)
        val expectedLeft = if (state.isMirrorMode) !state.arrowPointsLeft else state.arrowPointsLeft
        val isConflict = state.isMirrorMode || (state.shownOnLeftSide != expectedLeft)
        val correct = userTappedLeft == expectedLeft
        if (correct) sensory.onHit() else sensory.onError()
        val tierBefore = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 1750L, floorMs = 540L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(
            TrialEvent(
                isCorrect = correct,
                reactionTimeMs = rt,
                isSwitchTrial = isConflict,
                difficultyTier = tierBefore,
            )
        )
        uiState.value = state.copy(lastCorrect = correct)
        nextTrial()
    }

    private fun finishSession() {
        finished = true
        val conflictCost = TelemetryCalculator.computeSwitchCostMs(trials)
        _summary.value = GameSummary(
            gameId = GameId.CROSS_WIRE,
            modeLabel = "Simon + Antisaccade",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Spatial Conflict Cost",
            customMetricValue = conflictCost?.let { "$it ms" } ?: "—",
        )
    }
}

class CrossWirePlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.CROSS_WIRE
    override val title = "Cross Wire"
    override val category = CognitiveCategory.FLEXIBILITY
    override val accentColor = MindyColors.FlexMagenta
    override val instructionSummary =
        "Ignore which SIDE of the screen the arrow sits on. Follow the arrow normally in MAGENTA — or tap the OPPOSITE side in SIGNAL CORAL."
    override val modes = listOf(
        GameModeOption("simon_mirror", "Simon + Antisaccade", "Spatial incompatibility paired with coral mirror reversals."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val mirrorPct = (DifficultyCurves.asymptoticApproach(skillLevel, 0.18f, 0.72f, 5.5f) * 100f).roundToInt()
        val simonPct = (DifficultyCurves.asymptoticApproach(skillLevel, 0.35f, 0.85f, 5.5f) * 100f).roundToInt()
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 1750L, 540L, 5.5f)
        return listOf(
            ParameterStat("Mirror flips", "$mirrorPct%"),
            ParameterStat("Spatial clash", "$simonPct%"),
            ParameterStat("Target pace", "$pace ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawLine(MindyColors.FlexMagenta, Offset(size.width * 0.2f, size.height * 0.3f), Offset(size.width * 0.8f, size.height * 0.7f), 2.5.dp.toPx(), cap = StrokeCap.Round)
            drawLine(MindyColors.SignalCoral, Offset(size.width * 0.8f, size.height * 0.3f), Offset(size.width * 0.2f, size.height * 0.7f), 2.5.dp.toPx(), cap = StrokeCap.Round)
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = CrossWireController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as CrossWireController
        val state by ctrl.uiState.collectAsState()
        val cueColor = if (state.isMirrorMode) MindyColors.SignalCoral else MindyColors.FlexMagenta

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            GlowPill(
                text = if (state.isMirrorMode) "MIRROR • OPPOSITE" else "DIRECT • FOLLOW ARROW",
                accentColor = cueColor,
                selected = true,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                listOf(true, false).forEach { isLeftSlot ->
                    val showHere = state.shownOnLeftSide == isLeftSlot
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ObsidianCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(170.dp),
                            cornerRadius = 22.dp,
                            borderColor = when {
                                showHere -> cueColor
                                state.lastCorrect == true -> MindyColors.LogicEmerald.copy(alpha = 0.35f)
                                state.lastCorrect == false -> MindyColors.SignalCoral.copy(alpha = 0.35f)
                                else -> MindyColors.Hairline
                            },
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (showHere) {
                                            Modifier.background(
                                                Brush.radialGradient(
                                                    colors = listOf(cueColor.copy(alpha = 0.20f), Color.Transparent),
                                                ),
                                            )
                                        } else {
                                            Modifier
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (showHere) {
                                    Text(
                                        text = if (state.arrowPointsLeft) "←" else "→",
                                        fontSize = 68.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = cueColor,
                                    )
                                }
                            }
                        }
                        if (showHere) {
                            EllipticalContactShadow(width = 116.dp, height = 16.dp)
                        } else {
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                listOf("← LEFT" to true, "RIGHT →" to false).forEach { (lbl, isLeft) ->
                    MachinedTouchPad(
                        accentColor = cueColor,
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
