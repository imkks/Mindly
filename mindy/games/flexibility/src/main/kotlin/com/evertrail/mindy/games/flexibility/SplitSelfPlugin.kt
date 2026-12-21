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
import java.util.Locale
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
    private var paused = false
    private var finished = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(SplitSelfUiState())

    override fun start() {
        currentTrial = 0
        paused = false
        finished = false
        trials.clear()
        nextTrap()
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

    private fun generateTrap(): CrtTrap {
        val skill = staircase.effectiveSkillLevel
        val band = DifficultyCurves.bandedInt(skill, floatArrayOf(3.0f, 6.0f, 9.0f), intArrayOf(0, 1, 2, 3))
        val branchCount = if (skill >= 5.5f) 4 else 3
        val gap = when (band) {
            0 -> Random.nextInt(5, 9)
            1 -> Random.nextInt(3, 6)
            2 -> Random.nextInt(2, 4)
            else -> Random.nextInt(1, 3)
        }
        return when (Random.nextInt(branchCount)) {
            0 -> {
                // Denominator Neglect with foils so smaller denominator isn't always higher %
                val smallNum = Random.nextInt(1, 5)
                val smallDen = listOf(10, 20, 25).random()
                val smallPct = (smallNum * 100) / smallDen
                val bigDen = 100
                val largerDenWins = Random.nextBoolean()
                val bigNum = if (largerDenWins) {
                    (smallPct + gap).coerceIn(smallNum + 1, 65)
                } else {
                    (smallPct - gap).coerceIn(smallNum + 1, 60)
                }
                val finalSmallPct = (smallNum * 100.0 / smallDen).roundToInt()
                val bigPct = bigNum
                val safeBigNum = if (bigPct == finalSmallPct) bigNum + (if (largerDenWins) 1 else -1) else bigNum
                val swap = Random.nextBoolean()
                val smallText = "$smallNum winning orbs in $smallDen"
                val bigText = "$safeBigNum winning orbs in $bigDen"
                val smallIsBetter = finalSmallPct > safeBigNum
                CrtTrap(
                    categoryLabel = "DENOMINATOR NEGLECT",
                    prompt = "Which jar gives a HIGHER chance of drawing a winning orb?",
                    optionA = if (swap) bigText else smallText,
                    optionB = if (swap) smallText else bigText,
                    answerIsA = if (swap) !smallIsBetter else smallIsBetter,
                    explanation = "$smallNum/$smallDen = $finalSmallPct% vs $safeBigNum/$bigDen = $safeBigNum%",
                )
            }
            1 -> {
                // Framing Flip: tighter percentage delta at higher bands
                val passA = Random.nextInt(54, 88)
                val signedGap = if (Random.nextBoolean()) gap else -gap
                val failB = (100 - passA) + signedGap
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
            2 -> {
                // Proportional Gain Trap with foils so smaller stake isn't always higher %
                val baseA = listOf(20, 25, 40, 50).random()
                val baseB = baseA * listOf(4, 5).random()
                val pctA = listOf(16, 20, 24, 28, 32).random()
                val largerStakeWins = Random.nextBoolean()
                val pctB = if (largerStakeWins) {
                    (pctA + gap).coerceAtMost(48)
                } else {
                    (pctA - gap).coerceAtLeast(8)
                }
                val gainA = (baseA * pctA) / 100
                val gainB = (baseB * pctB) / 100
                val truePctA = (gainA * 100.0 / baseA).roundToInt()
                val truePctB = (gainB * 100.0 / baseB).roundToInt()
                val adjustedGainB = if (truePctA == truePctB) gainB + if (largerStakeWins) (baseB / 50).coerceAtLeast(1) else -(baseB / 50).coerceAtLeast(1) else gainB
                val finalPctB = (adjustedGainB * 100.0 / baseB).roundToInt()
                val aIsBetter = truePctA > finalPctB
                val swap = Random.nextBoolean()
                val textA = "+$$gainA on a $$baseA stake"
                val textB = "+$$adjustedGainB on a $$baseB stake"
                CrtTrap(
                    categoryLabel = "RATIO OVERRIDE",
                    prompt = "Which option delivers a HIGHER percentage return?",
                    optionA = if (swap) textB else textA,
                    optionB = if (swap) textA else textB,
                    answerIsA = if (swap) !aIsBetter else aIsBetter,
                    explanation = "$truePctA% return vs $finalPctB% return",
                )
            }
            else -> {
                // Compound Discount Override (20% then 20% = 36% off, not 40%!)
                val d1 = listOf(10, 15, 20, 25, 30).random()
                val d2 = listOf(10, 20, 25).random()
                val compoundOff = 100 - ((100 - d1) * (100 - d2) / 100.0).roundToInt()
                val singleOff = (compoundOff + if (Random.nextBoolean()) gap else -gap).coerceIn(12, 65)
                val finalSingleOff = if (singleOff == compoundOff) compoundOff + 2 else singleOff
                val singleWins = finalSingleOff > compoundOff
                val swap = Random.nextBoolean()
                val textA = "$finalSingleOff% off once"
                val textB = "$d1% off, then $d2% off remaining"
                CrtTrap(
                    categoryLabel = "COMPOUND DISCOUNT",
                    prompt = "Which discount saves MORE money overall?",
                    optionA = if (swap) textB else textA,
                    optionB = if (swap) textA else textB,
                    answerIsA = if (swap) !singleWins else singleWins,
                    explanation = "Stacked $d1% + $d2% = $compoundOff% off vs $finalSingleOff% off",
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
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = "Pause System 1 — compute the true ratio!",
        )
    }

    fun choose(isOptionA: Boolean) {
        if (paused || finished) return
        val state = uiState.value
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - trialStartMs, baselineLatencyMs)
        val correct = isOptionA == state.trap.answerIsA
        if (correct) sensory.onHit() else sensory.onError()
        val tierBefore = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 7500L, floorMs = 2400L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.25f)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = tierBefore))
        uiState.value = state.copy(
            lastCorrect = correct,
            lastFeedback = if (correct) "Override! ${state.trap.explanation}" else "Trap caught you: ${state.trap.explanation}",
        )
        nextTrap()
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.SPLIT_SELF,
            modeLabel = "Procedural CRT Traps",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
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
        val band = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(3.0f, 6.0f, 9.0f), intArrayOf(0, 1, 2, 3))
        val margin = when (band) {
            0 -> "Clear (±5–8%)"
            1 -> "Medium (±3–5%)"
            2 -> "Tight (±2–3%)"
            else -> "Razor (±1–2%)"
        }
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 7500L, 2400L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Ratio margin", margin),
            ParameterStat("Target pace", String.format(Locale.US, "%.1fs", paceSec)),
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
