package com.evertrail.mindy.games.flexibility

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SwapHoriz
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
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
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private enum class SortRule(val label: String) {
    SHAPE("SORT BY SHAPE"),
    COLOR("SORT BY COLOR"),
    COUNT("SORT BY COUNT"),
}

private enum class CardShape { CIRCLE, DIAMOND, TRIANGLE }

private enum class CardHue(val color: Color) {
    CYAN(Color(0xFF22D3EE)),
    VIOLET(Color(0xFFA78BFA)),
    AMBER(Color(0xFFF59E0B)),
}

private data class SortCard(
    val shape: CardShape,
    val hue: CardHue,
    val count: Int,
    val caption: String,
)

private val RULE_SWITCH_BINS = listOf(
    SortCard(CardShape.CIRCLE, CardHue.CYAN, 1, "1 Circle"),
    SortCard(CardShape.DIAMOND, CardHue.VIOLET, 2, "2 Diamonds"),
    SortCard(CardShape.TRIANGLE, CardHue.AMBER, 3, "3 Triangles"),
)

private data class RuleSwitchState(
    val activeRule: SortRule = SortRule.SHAPE,
    val isSwitchTrial: Boolean = false,
    val stimulus: SortCard = SortCard(CardShape.TRIANGLE, CardHue.AMBER, 3, ""),
    val trial: Int = 1,
    val totalTrials: Int = 24,
    val switchCostMs: Int? = null,
    val flashBinIdx: Int? = null,
    val lastCorrect: Boolean? = null,
)

private class RuleSwitchController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTrials = 24
    private val trials = mutableListOf<TrialEvent>()
    private var paused = false
    private var finished = false
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var job: Job? = null
    private var trialStartMs = 0L
    private var previousRule: SortRule? = null

    private val _state = MutableStateFlow(RuleSwitchState(totalTrials = totalTrials))
    val state: StateFlow<RuleSwitchState> = _state.asStateFlow()

    private val _hudState = MutableStateFlow(GameHudState(progressLabel = "Trial 1 / $totalTrials", currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    override fun start() {
        paused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        previousRule = null
        trials.clear()
        nextTrial(1)
    }

    override fun pause() {
        if (paused || finished) return
        paused = true
        pauseStartMs = System.currentTimeMillis()
        job?.cancel()
    }

    override fun resume() {
        if (!paused || finished) return
        paused = false
        val delta = if (pauseStartMs > 0L) (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L) else 0L
        pauseStartMs = 0L
        val cur = _state.value
        if (cur.flashBinIdx != null) {
            if (cur.trial >= totalTrials) finishSession() else nextTrial(cur.trial + 1)
        } else {
            pausedAccumMs += delta
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun nextTrial(trialNum: Int) {
        val skill = staircase.effectiveSkillLevel
        val availableRules = if (skill < 2.5f) {
            listOf(SortRule.SHAPE, SortRule.COLOR)
        } else {
            SortRule.entries
        }
        val baseSwitchProb = DifficultyCurves.asymptoticApproach(skill, start = 0.25f, ceiling = 0.72f, halfLifeLevels = 5.5f)
        val switchProb = (if (modeId == "rapid") baseSwitchProb + 0.12f else baseSwitchProb).coerceAtMost(0.82f)
        val activeRule = if (previousRule == null || previousRule !in availableRules) {
            SortRule.SHAPE
        } else if (Random.nextFloat() < switchProb) {
            availableRules.filter { it != previousRule }.random()
        } else {
            previousRule!!
        }
        val switched = previousRule != null && activeRule != previousRule
        previousRule = activeRule

        // Higher tiers increase full 3-way conflict (each dimension maps to a DIFFERENT bin — no 2-way congruence)
        val conflictBias = DifficultyCurves.asymptoticApproach(skill, start = 0.35f, ceiling = 0.92f, halfLifeLevels = 5.0f)
        val shape: CardShape
        val hue: CardHue
        val count: Int
        if (Random.nextFloat() < conflictBias) {
            val perm = listOf(0, 1, 2).shuffled()
            shape = CardShape.entries[perm[0]]
            hue = CardHue.entries[perm[1]]
            count = perm[2] + 1
        } else {
            shape = CardShape.entries.random()
            hue = CardHue.entries.random()
            count = (1..3).random()
        }
        val stim = SortCard(shape, hue, count, "")

        if (switched) sensory.onRuleShift()

        pausedAccumMs = 0L
        trialStartMs = System.currentTimeMillis()
        _state.value = RuleSwitchState(
            activeRule = activeRule,
            isSwitchTrial = switched,
            stimulus = stim,
            trial = trialNum,
            totalTrials = totalTrials,
            switchCostMs = TelemetryCalculator.computeSwitchCostMs(trials),
        )
        pushHud(trialNum)
    }

    fun onBinTap(binIdx: Int) {
        if (paused || finished) return
        val cur = _state.value
        if (cur.flashBinIdx != null) return
        val bin = RULE_SWITCH_BINS.getOrNull(binIdx) ?: return
        val stim = cur.stimulus
        val correct = when (cur.activeRule) {
            SortRule.SHAPE -> stim.shape == bin.shape
            SortRule.COLOR -> stim.hue == bin.hue
            SortRule.COUNT -> stim.count == bin.count
        }
        val now = System.currentTimeMillis()
        val rawRt = (now - trialStartMs - pausedAccumMs).coerceAtLeast(100L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)

        if (correct) sensory.onHit() else sensory.onError()
        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 2100L, floorMs = 640L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(
            TrialEvent(
                isCorrect = correct,
                reactionTimeMs = rt,
                isSwitchTrial = cur.isSwitchTrial,
                difficultyTier = preTier,
                timestampMs = now,
            ),
        )
        val newSwitchCost = TelemetryCalculator.computeSwitchCostMs(trials)
        _state.value = cur.copy(
            flashBinIdx = binIdx,
            lastCorrect = correct,
            switchCostMs = newSwitchCost,
        )
        pushHud(cur.trial)

        job?.cancel()
        job = scope.launch {
            delay(if (modeId == "rapid") 200L else 300L)
            if (paused || finished) return@launch
            if (cur.trial >= totalTrials) {
                finishSession()
            } else {
                nextTrial(cur.trial + 1)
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
        val switchCost = TelemetryCalculator.computeSwitchCostMs(trials)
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
            gameId = GameId.RULE_SWITCH,
            modeLabel = if (modeId == "rapid") "Rapid Switch Sprint" else "Cued Rule Switch",
            accuracy = acc,
            medianRtMs = median,
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "SWITCH COST",
            customMetricValue = switchCost?.let { "$it ms" } ?: "—",
        )
    }
}

class RuleSwitchPlugin @Inject constructor() : BrainGamePlugin {
    override val id: GameId = GameId.RULE_SWITCH
    override val title: String = "Rule Switch"
    override val category: CognitiveCategory = CognitiveCategory.FLEXIBILITY
    override val accentColor: Color = MindyColors.FlexEmerald
    override val instructionSummary: String =
        "Follow the active sorting rule banner (Shape, Color, or Count) and tap the matching sorting bin immediately. Ignore competing attributes."
    override val modes: List<GameModeOption> = listOf(
        GameModeOption("standard", "Cued Rule Switch", "Balanced switch frequency measuring true Switch Cost (ms)."),
        GameModeOption("rapid", "Rapid Switch Sprint", "Frequent rule flips with minimal inter-trial recovery."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val rules = if (skillLevel < 2.5f) 2 else 3
        val baseSwitch = DifficultyCurves.asymptoticApproach(skillLevel, 0.25f, 0.72f, 5.5f)
        val switchPct = ((if (modeId == "rapid") baseSwitch + 0.12f else baseSwitch).coerceAtMost(0.82f) * 100f).roundToInt()
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 2100L, 640L, 5.5f)
        return listOf(
            ParameterStat("Active rules", "$rules"),
            ParameterStat("Switch rate", "$switchPct%"),
            ParameterStat("Target pace", "$pace ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Icon(
            imageVector = Icons.Rounded.SwapHoriz,
            contentDescription = null,
            tint = accentColor,
            modifier = modifier,
        )
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = RuleSwitchController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as RuleSwitchController
        val state by ctrl.state.collectAsState()
        val palette = LocalMindyPalette.current

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(4.dp))

            // Explicit Active Rule Banner
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = palette.flexEmerald.copy(alpha = 0.08f),
                border = BorderStroke(1.5.dp, if (state.isSwitchTrial) palette.flexEmerald else palette.flexEmerald.copy(alpha = 0.5f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            tint = palette.flexEmerald,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (state.isSwitchTrial) "ACTIVE RULE · SWITCHED" else "ACTIVE RULE · HOLD",
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp,
                            color = palette.flexEmerald,
                        )
                    }
                    Text(
                        text = state.activeRule.label,
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = palette.textPrimary,
                    )
                }
            }

            // Central Stimulus Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(248.dp),
                shape = RoundedCornerShape(24.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairlineStrong),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    StimulusShapeCluster(
                        card = state.stimulus,
                        shapeSize = 54.dp,
                    )
                }
            }

            // Bottom Sorting Bins
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                RULE_SWITCH_BINS.forEachIndexed { idx, bin ->
                    val flashed = state.flashBinIdx == idx
                    val bg = when {
                        flashed && state.lastCorrect == true -> palette.flexEmerald.copy(alpha = 0.16f)
                        flashed && state.lastCorrect == false -> palette.signalCoral.copy(alpha = 0.16f)
                        else -> palette.surfaceCard
                    }
                    val border = when {
                        flashed && state.lastCorrect == true -> palette.flexEmerald
                        flashed && state.lastCorrect == false -> palette.signalCoral
                        else -> palette.hairline
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(106.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { ctrl.onBinTap(idx) },
                        shape = RoundedCornerShape(16.dp),
                        color = bg,
                        border = BorderStroke(if (flashed) 1.5.dp else 1.dp, border),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            StimulusShapeCluster(
                                card = bin,
                                shapeSize = 24.dp,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = bin.caption,
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                color = palette.textSecondary,
                            )
                        }
                    }
                }
            }

            // Bottom Minimal Footer
            val switchLabel = state.switchCostMs?.let { "Switch Cost $it ms" } ?: "Measuring Switch Cost"
            Text(
                text = "Match active dimension only · $switchLabel",
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = palette.textMuted,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}

@Composable
private fun StimulusShapeCluster(
    card: SortCard,
    shapeSize: Dp,
) {
    if (card.count == 3 && shapeSize >= 40.dp) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SingleVectorShape(card.shape, card.hue.color, shapeSize)
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                SingleVectorShape(card.shape, card.hue.color, shapeSize)
                SingleVectorShape(card.shape, card.hue.color, shapeSize)
            }
        }
    } else {
        Row(
            horizontalArrangement = Arrangement.spacedBy(if (shapeSize >= 40.dp) 18.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(card.count) {
                SingleVectorShape(card.shape, card.hue.color, shapeSize)
            }
        }
    }
}

@Composable
private fun SingleVectorShape(
    shape: CardShape,
    color: Color,
    size: Dp,
) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val pad = 3.dp.toPx()
        val stroke = Stroke(width = (if (w > 100f) 2.6.dp else 2.dp).toPx(), join = StrokeJoin.Round)
        val fill = color.copy(alpha = 0.20f)
        when (shape) {
            CardShape.CIRCLE -> {
                val r = (minOf(w, h) - pad * 2) / 2f
                drawCircle(color = fill, radius = r, center = Offset(w / 2f, h / 2f))
                drawCircle(color = color, radius = r, center = Offset(w / 2f, h / 2f), style = stroke)
            }
            CardShape.DIAMOND -> {
                val p = Path().apply {
                    moveTo(w / 2f, pad)
                    lineTo(w - pad, h / 2f)
                    lineTo(w / 2f, h - pad)
                    lineTo(pad, h / 2f)
                    close()
                }
                drawPath(p, color = fill)
                drawPath(p, color = color, style = stroke)
            }
            CardShape.TRIANGLE -> {
                val p = Path().apply {
                    moveTo(w / 2f, pad)
                    lineTo(w - pad, h - pad)
                    lineTo(pad, h - pad)
                    close()
                }
                drawPath(p, color = fill)
                drawPath(p, color = color, style = stroke)
            }
        }
    }
}
