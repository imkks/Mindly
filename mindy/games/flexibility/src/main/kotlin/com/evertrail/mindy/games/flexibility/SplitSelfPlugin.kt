package com.evertrail.mindy.games.flexibility

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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

private data class CrtTrap(
    val categoryLabel: String,
    val prompt: String,
    val optionA: String,
    val optionB: String,
    val answerIsA: Boolean,
    val explanation: String,
)

private data class SplitSelfUiState(
    val trap: CrtTrap = CrtTrap("", "", "", "", true, ""),
    val lastFeedback: String = "",
    val lastCorrect: Boolean? = null,
)

private class SplitSelfController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTrials = 16
    private var currentTrial = 0
    private var trialStartMs = 0L
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(SplitSelfUiState())

    override fun start() {
        currentTrial = 0
        trials.clear()
        nextTrap()
    }

    override fun pause() {}
    override fun resume() { trialStartMs = System.currentTimeMillis() }
    override fun stop() { scope.cancel() }

    private fun generateTrap(): CrtTrap {
        val skill = staircase.effectiveSkillLevel
        val tight = skill >= 4.5f
        return when (Random.nextInt(3)) {
            0 -> {
                // Denominator Neglect: narrower margin at higher skill!
                val smallNum = Random.nextInt(1, 4)
                val smallDen = smallNum * listOf(5, 8, 10).random()
                val smallPct = (smallNum * 100.0 / smallDen)
                val bigDen = 100
                val gap = if (tight) Random.nextInt(1, 3) else Random.nextInt(3, 7)
                val bigNum = (smallPct - gap).roundToInt().coerceIn(smallNum + 1, 30)
                val bigPct = bigNum.toDouble()
                val swap = Random.nextBoolean()
                val smallText = "$smallNum winning orbs in $smallDen"
                val bigText = "$bigNum winning orbs in $bigDen"
                CrtTrap(
                    categoryLabel = "DENOMINATOR NEGLECT",
                    prompt = "Which jar gives a HIGHER chance of drawing a winning orb?",
                    optionA = if (swap) bigText else smallText,
                    optionB = if (swap) smallText else bigText,
                    answerIsA = !swap,
                    explanation = "$smallNum/$smallDen = ${smallPct.roundToInt()}% vs $bigNum/$bigDen = ${bigPct.roundToInt()}%",
                )
            }
            1 -> {
                // Framing Flip: tighter percentage delta at higher skill!
                val passA = Random.nextInt(58, 86)
                val deltaList = if (tight) listOf(-3, -2, -1, 1, 2, 3) else listOf(-8, -6, 6, 8)
                val failB = (100 - passA) + deltaList.random()
                val passB = 100 - failB
                val aIsBetter = passA > passB
                val swap = Random.nextBoolean()
                val textA = "$passA% Success Rate"
                val textB = "$failB% Failure Rate"
                CrtTrap(
                    categoryLabel = "FRAMING FLIP",
                    prompt = "Which protocol has the HIGHER true success rate?",
                    optionA = if (swap) textB else textA,
                    optionB = if (swap) textA else textB,
                    answerIsA = if (swap) !aIsBetter else aIsBetter,
                    explanation = "$failB% failure = $passB% success vs $passA% success",
                )
            }
            else -> {
                // Proportional Gain Trap: closer percentage returns at higher skill!
                val baseA = listOf(20, 25, 40, 50).random()
                val rateA = if (tight) listOf(0.20, 0.24, 0.25).random() else listOf(0.30, 0.40).random()
                val gainA = (baseA * rateA).roundToInt()
                val baseB = baseA * listOf(4, 5).random()
                val rateB = if (tight) listOf(0.15, 0.16, 0.18).random() else listOf(0.10, 0.12).random()
                val gainB = (baseB * rateB).roundToInt()
                val pctA = (gainA * 100.0 / baseA).roundToInt()
                val pctB = (gainB * 100.0 / baseB).roundToInt()
                val swap = Random.nextBoolean()
                val textA = "+$$gainA on a $$baseA stake"
                val textB = "+$$gainB on a $$baseB stake"
                CrtTrap(
                    categoryLabel = "RATIO OVERRIDE",
                    prompt = "Which option delivers a HIGHER percentage return?",
                    optionA = if (swap) textB else textA,
                    optionB = if (swap) textA else textB,
                    answerIsA = !swap,
                    explanation = "$pctA% return vs $pctB% return",
                )
            }
        }
    }

    private fun nextTrap() {
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        currentTrial++
        trialStartMs = System.currentTimeMillis()
        uiState.value = uiState.value.copy(trap = generateTrap())
        _hudState.value = GameHudState(
            progressLabel = "Trap $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = "Pause System 1 — compute the true ratio!",
        )
    }

    fun choose(isOptionA: Boolean) {
        val state = uiState.value
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - trialStartMs, baselineLatencyMs)
        val correct = isOptionA == state.trap.answerIsA
        if (correct) sensory.onHit() else sensory.onError()
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 7500L, floorMs = 2400L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = staircase.currentTier))
        uiState.value = state.copy(
            lastCorrect = correct,
            lastFeedback = if (correct) "Override! ${state.trap.explanation}" else "Trap caught you: ${state.trap.explanation}",
        )
        nextTrap()
    }

    private fun finishSession() {
        _summary.value = GameSummary(
            gameId = GameId.SPLIT_SELF,
            modeLabel = "Procedural System-1 Traps",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "System-2 Override Rate",
            customMetricValue = "${(staircase.overallAccuracy * 100f).roundToInt()}%",
        )
    }
}

class SplitSelfPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.SPLIT_SELF
    override val title = "Split Self"
    override val category = CognitiveCategory.FLEXIBILITY
    override val accentColor = MindyColors.FlexMagenta
    override val instructionSummary =
        "Infinitely generated cognitive traps designed to fool fast intuition. Override System 1 with deliberate math on Denominator Neglect, Framing Flips, and Ratios."
    override val modes = listOf(
        GameModeOption("procedural", "Procedural CRT Traps", "Zero static riddles — fresh structural traps every run."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val margin = if (skillLevel >= 4.5f) "Tight (±1–3%)" else "Clear (±4–8%)"
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 7500L, 2400L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Ratio margin", margin),
            ParameterStat("Target pace", "${"%.1f".format(paceSec)}s"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawCircle(MindyColors.FlexMagenta.copy(alpha = 0.45f), size.minDimension * 0.34f, Offset(size.width * 0.35f, size.height * 0.5f))
            drawCircle(MindyColors.SpeedCyan.copy(alpha = 0.65f), size.minDimension * 0.34f, Offset(size.width * 0.65f, size.height * 0.5f))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = SplitSelfController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as SplitSelfController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlowPill(state.trap.categoryLabel, MindyColors.FlexMagenta, selected = true)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ObsidianCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 22.dp,
                    ) {
                        Text(
                            text = state.trap.prompt,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MindyColors.TextPrimary,
                        )
                    }
                    EllipticalContactShadow(width = 210.dp, height = 18.dp)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                listOf(state.trap.optionA to true, state.trap.optionB to false).forEach { (txt, isA) ->
                    MachinedTouchPad(
                        accentColor = MindyColors.FlexMagenta,
                        onClick = { ctrl.choose(isA) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 88.dp,
                        cornerRadius = 20.dp,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(txt, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                        }
                    }
                }
            }

            Text(
                text = state.lastFeedback,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.lastCorrect == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}
