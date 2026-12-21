package com.evertrail.mindy.games.flexibility

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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

private enum class WcstRule { COLOR, SHAPE, COUNT }
private enum class TokenShape { CIRCLE, TRIANGLE, SQUARE }

private data class WcstToken(
    val colorIdx: Int, // 0 cyan, 1 magenta, 2 amber
    val shape: TokenShape,
    val count: Int, // 1..3
)

private data class ShapeSortUiState(
    val token: WcstToken = WcstToken(0, TokenShape.CIRCLE, 1),
    val lastFeedback: Boolean? = null,
    val ruleJustShiftedNote: String = "",
    val streak: Int = 0,
    val perseverativeErrors: Int = 0,
)

private class ShapeSortController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTrials = 28
    private var currentTrial = 0
    private var activeRule = WcstRule.COLOR
    private var previousRule: WcstRule? = null
    private var streakOnRule = 0
    private var shiftThreshold = 6
    private var trialStartMs = 0L
    private var perseverativeErrors = 0
    private val trials = mutableListOf<TrialEvent>()
    private var isRuleSwitchTrial = false
    private var inDiscoveryWindow = false
    private var discoveryMissesOnShift = 0
    private var receivedErrorOnShift = false
    private var paused = false
    private var finished = false

    // 3 fixed reference bins matching index 0, 1, 2:
    // Bin 0: 1 Cyan Circle | Bin 1: 2 Magenta Triangles | Bin 2: 3 Amber Squares
    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(ShapeSortUiState())

    private fun activePool(): List<WcstRule> =
        if (staircase.effectiveSkillLevel < 2.8f) listOf(WcstRule.COLOR, WcstRule.SHAPE) else WcstRule.entries

    private fun nextShiftThreshold(): Int {
        val base = DifficultyCurves.bandedInt(staircase.effectiveSkillLevel, floatArrayOf(3.0f, 6.0f, 9.0f), intArrayOf(7, 6, 5, 4))
        return (base..base + 1).random()
    }

    override fun start() {
        currentTrial = 0
        streakOnRule = 0
        perseverativeErrors = 0
        previousRule = null
        activeRule = activePool().random()
        shiftThreshold = nextShiftThreshold()
        isRuleSwitchTrial = false
        inDiscoveryWindow = modeId != "cued"
        discoveryMissesOnShift = 0
        receivedErrorOnShift = false
        paused = false
        finished = false
        trials.clear()
        nextToken()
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

    private fun nextToken() {
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        currentTrial++
        // Generate ambiguous card where active attributes point to distinct bins (classic WCST)
        val c = Random.nextInt(3)
        var sIdx = Random.nextInt(3)
        while (sIdx == c) sIdx = Random.nextInt(3)
        val n = (0..2).firstOrNull { it != c && it != sIdx }?.plus(1) ?: Random.nextInt(1, 4)
        trialStartMs = System.currentTimeMillis()
        uiState.value = uiState.value.copy(
            token = WcstToken(colorIdx = c, shape = TokenShape.entries[sIdx], count = n),
            streak = streakOnRule,
            perseverativeErrors = perseverativeErrors,
        )
        updateHud(
            if (modeId == "cued") "Active rule: ${activeRule.name}"
            else "Deduce the hidden rule from feedback!"
        )
    }

    fun selectBin(binIndex: Int) {
        if (paused || finished) return
        val token = uiState.value.token
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - trialStartMs, baselineLatencyMs)

        val correctBin = binFor(token, activeRule)
        val correct = binIndex == correctBin
        val wasSwitchTrial = isRuleSwitchTrial
        val tierBefore = staircase.currentTier
        val isSilentWcst = modeId != "cued"

        if (correct) {
            sensory.onHit()
            streakOnRule++
            isRuleSwitchTrial = false
            inDiscoveryWindow = false
            discoveryMissesOnShift = 0
            receivedErrorOnShift = false
        } else {
            sensory.onError()
            val prevBin = previousRule?.let { binFor(token, it) }
            // Count perseverative errors only after negative feedback (not the initial blind shift probe)
            if (receivedErrorOnShift && prevBin != null && binIndex == prevBin) {
                perseverativeErrors++
            }
            receivedErrorOnShift = true
            streakOnRule = 0
            if (isSilentWcst && inDiscoveryWindow) {
                discoveryMissesOnShift++
            }
        }

        // Exempt unavoidable blind discovery probe (first miss after a silent shift) from staircase penalty
        val exemptDiscoveryMiss = isSilentWcst && !correct && inDiscoveryWindow && discoveryMissesOnShift == 1
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 2400L, floorMs = 780L, halfLifeLevels = 5.5f)
        if (!exemptDiscoveryMiss) {
            staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        }
        trials.add(
            TrialEvent(
                isCorrect = correct,
                reactionTimeMs = rt,
                isSwitchTrial = wasSwitchTrial,
                difficultyTier = tierBefore,
            )
        )

        var note = if (correct) "Match!" else "No match — try another dimension"
        if (streakOnRule >= shiftThreshold) {
            previousRule = activeRule
            val pool = activePool()
            activeRule = pool.filter { it != activeRule }.randomOrNull() ?: pool.first()
            streakOnRule = 0
            shiftThreshold = nextShiftThreshold()
            isRuleSwitchTrial = true
            if (isSilentWcst) {
                // Keep WCST shift genuinely silent (no audio chime or spoiled text banner)
                inDiscoveryWindow = true
                discoveryMissesOnShift = 0
                receivedErrorOnShift = false
                note = "Match!"
            } else {
                sensory.onRuleShift()
                note = "Rule shifted → ${activeRule.name}"
            }
        }

        uiState.value = uiState.value.copy(lastFeedback = correct, ruleJustShiftedNote = note)
        nextToken()
    }

    private fun binFor(token: WcstToken, rule: WcstRule): Int = when (rule) {
        WcstRule.COLOR -> token.colorIdx
        WcstRule.SHAPE -> token.shape.ordinal
        WcstRule.COUNT -> token.count - 1
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Card $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.SHAPE_SORT,
            modeLabel = if (modeId == "cued") "Cued Rule" else "Silent WCST",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Perseverative Errors",
            customMetricValue = "$perseverativeErrors",
        )
    }
}

class ShapeSortPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.SHAPE_SORT
    override val title = "Shape Sort"
    override val category = CognitiveCategory.FLEXIBILITY
    override val accentColor = MindyColors.FlexMagenta
    override val instructionSummary =
        "Sort the center token into one of 3 reference bins by COLOR, SHAPE, or COUNT. In Silent WCST mode the active rule is hidden and shifts without warning!"
    override val modes = listOf(
        GameModeOption("wcst", "Silent WCST", "Infer the hidden sorting rule from feedback; shifts silently."),
        GameModeOption("cued", "Cued Rule", "Shows the active rule explicitly as you sort."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val dims = if (skillLevel < 2.8f) 2 else 3
        val shift = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(3.0f, 6.0f, 9.0f), intArrayOf(7, 6, 5, 4))
        val cues = if (modeId == "cued") "Explicit" else "Silent"
        return listOf(
            ParameterStat("Dimensions", "$dims"),
            ParameterStat("Shift cadence", "Every $shift–${shift + 1}"),
            ParameterStat("Rule cues", cues),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawCircle(MindyColors.SpeedCyan, 7.dp.toPx(), Offset(size.width * 0.25f, size.height * 0.65f))
            drawRect(MindyColors.FlexMagenta, Offset(size.width * 0.42f, size.height * 0.22f), Size(14.dp.toPx(), 14.dp.toPx()))
            drawCircle(MindyColors.MemoryAmber, 7.dp.toPx(), Offset(size.width * 0.78f, size.height * 0.65f))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = ShapeSortController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as ShapeSortController
        val state by ctrl.uiState.collectAsState()

        val palette = listOf(MindyColors.SpeedCyan, MindyColors.FlexMagenta, MindyColors.MemoryAmber)
        val bins = listOf(
            WcstToken(0, TokenShape.CIRCLE, 1),
            WcstToken(1, TokenShape.TRIANGLE, 2),
            WcstToken(2, TokenShape.SQUARE, 3),
        )

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(8.dp))

            val feedbackColor = when (state.lastFeedback) {
                true -> MindyColors.LogicEmerald
                false -> MindyColors.SignalCoral
                null -> null
            }

            // Central Token Card
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ObsidianCard(
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .height(210.dp),
                    cornerRadius = 24.dp,
                    borderColor = when (state.lastFeedback) {
                        true -> MindyColors.LogicEmerald.copy(alpha = 0.78f)
                        false -> MindyColors.SignalCoral.copy(alpha = 0.85f)
                        null -> MindyColors.Hairline
                    },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (feedbackColor != null) {
                                    Modifier.background(
                                        Brush.radialGradient(
                                            colors = listOf(feedbackColor.copy(alpha = 0.14f), Color.Transparent),
                                        ),
                                    )
                                } else {
                                    Modifier
                                },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        TokenShapesRow(state.token, palette[state.token.colorIdx], shapeSize = 36f)
                        Spacer(Modifier.height(14.dp))
                        if (state.ruleJustShiftedNote.isNotBlank()) {
                            Text(
                                text = state.ruleJustShiftedNote,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (state.lastFeedback == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
                            )
                        }
                    }
                }
                EllipticalContactShadow(width = 180.dp, height = 22.dp)
            }

            // 3 Reference Bins
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                bins.forEachIndexed { idx, binToken ->
                    MachinedTouchPad(
                        accentColor = palette[idx],
                        onClick = { ctrl.selectBin(idx) },
                        modifier = Modifier.weight(1f),
                        height = 106.dp,
                        cornerRadius = 16.dp,
                    ) {
                        TokenShapesRow(binToken, palette[binToken.colorIdx], shapeSize = 20f)
                    }
                }
            }
        }
    }
}

@Composable
private fun TokenShapesRow(token: WcstToken, color: Color, shapeSize: Float) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(token.count) {
            Canvas(modifier = Modifier.size(shapeSize.dp)) {
                val w = size.width
                val h = size.height
                when (token.shape) {
                    TokenShape.CIRCLE -> drawCircle(color, radius = size.minDimension * 0.44f)
                    TokenShape.SQUARE -> drawRect(color, topLeft = Offset(w * 0.1f, h * 0.1f), size = Size(w * 0.8f, h * 0.8f))
                    TokenShape.TRIANGLE -> {
                        val p = Path().apply {
                            moveTo(w / 2f, h * 0.08f)
                            lineTo(w * 0.92f, h * 0.88f)
                            lineTo(w * 0.08f, h * 0.88f)
                            close()
                        }
                        drawPath(p, color)
                    }
                }
            }
        }
    }
}
