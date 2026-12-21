package com.evertrail.mindy.games.focus

import androidx.compose.foundation.Canvas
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

private data class NoiseUiState(
    val centerPointsLeft: Boolean = true,
    val flankerPointsLeft: Boolean = false,
    val distractorBanner: String = "SYSTEM PING • IGNORE",
    val showBannerTop: Boolean = true,
    val showBanner: Boolean = false,
    val flankerPairs: Int = 2,
    val lastCorrect: Boolean? = null,
)

private class NoiseFilterController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val banners = listOf("NEW ALERT • 2m", "SYNC INTERRUPT", "UPDATE READY", "UNREAD SIGNAL (4)", "NOISE BURST")
    private val totalTrials = 24
    private var currentTrial = 0
    private var congruentCount = 0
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

    val uiState = MutableStateFlow(NoiseUiState())

    override fun start() {
        currentTrial = 0
        congruentCount = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        nextTrial()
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

    private fun nextTrial() {
        if (finished) return
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        val remainingInclThis = totalTrials - currentTrial
        currentTrial++
        val skill = staircase.effectiveSkillLevel
        val centerLeft = Random.nextBoolean()
        val incongruentProb = DifficultyCurves.asymptoticApproach(skill, start = 0.35f, ceiling = 0.88f, halfLifeLevels = 5.0f)
        val forceCongruent = congruentCount < 4 && remainingInclThis <= (4 - congruentCount)
        val incongruent = !forceCongruent && Random.nextFloat() < incongruentProb
        if (!incongruent) congruentCount++
        val flankerLeft = if (incongruent) !centerLeft else centerLeft
        val flankerPairs = DifficultyCurves.bandedInt(skill, floatArrayOf(2.5f, 5.5f, 8.5f), intArrayOf(1, 2, 3, 4))
        val bannerProb = if (skill < 2.2f) 0f else DifficultyCurves.asymptoticApproach(skill - 1.2f, start = 0.30f, ceiling = 1.0f, halfLifeLevels = 3.5f)
        pausedAccumMs = 0L
        trialStartMs = System.currentTimeMillis()
        uiState.value = NoiseUiState(
            centerPointsLeft = centerLeft,
            flankerPointsLeft = flankerLeft,
            distractorBanner = banners.random(),
            showBannerTop = Random.nextBoolean(),
            showBanner = Random.nextFloat() < bannerProb,
            flankerPairs = flankerPairs,
            lastCorrect = uiState.value.lastCorrect,
        )
        _hudState.value = GameHudState(
            progressLabel = "Signal $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = "Focus ONLY on the center arrow!",
        )
    }

    fun respond(userLeft: Boolean) {
        if (isPaused || finished) return
        val state = uiState.value
        val rawRt = (System.currentTimeMillis() - trialStartMs - pausedAccumMs).coerceAtLeast(80L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val correct = userLeft == state.centerPointsLeft
        val incongruent = state.centerPointsLeft != state.flankerPointsLeft
        if (correct) sensory.onHit() else sensory.onError()
        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 1250L, floorMs = 420L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, isSwitchTrial = incongruent, difficultyTier = preTier))
        uiState.value = state.copy(lastCorrect = correct)
        nextTrial()
    }

    private fun finishSession() {
        finished = true
        val cost = TelemetryCalculator.computeSwitchCostMs(trials)
        _summary.value = GameSummary(
            gameId = GameId.NOISE_FILTER,
            modeLabel = "Eriksen Flanker",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Flanker Distractor Cost",
            customMetricValue = cost?.let { "$it ms" } ?: "—",
        )
    }
}

class NoiseFilterPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.NOISE_FILTER
    override val title = "Noise Filter"
    override val category = CognitiveCategory.FOCUS
    override val accentColor = MindyColors.FocusViolet
    override val instructionSummary =
        "Ignore the flanking arrows and flashing notification banners. Tap strictly for the direction of the single CENTER arrow."
    override val modes = listOf(
        GameModeOption("flanker", "Eriksen Flanker", "Suppresses peripheral flankers and fake alert clutter."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val conflictPct = (DifficultyCurves.asymptoticApproach(skillLevel, 0.35f, 0.88f, 5.0f) * 100f).roundToInt()
        val pairs = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.5f, 5.5f, 8.5f), intArrayOf(1, 2, 3, 4))
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 1250L, 420L, 5.5f)
        return listOf(
            ParameterStat("Flankers", "${pairs * 2}"),
            ParameterStat("Conflict", "$conflictPct%"),
            ParameterStat("Target pace", "$pace ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val midY = size.height / 2f
            drawLine(MindyColors.TextMuted.copy(alpha = 0.4f), Offset(0f, midY - 10.dp.toPx()), Offset(size.width, midY - 10.dp.toPx()), 1.5.dp.toPx())
            drawCircle(MindyColors.FocusViolet, 6.dp.toPx(), Offset(size.width / 2f, midY))
            drawLine(MindyColors.TextMuted.copy(alpha = 0.4f), Offset(0f, midY + 10.dp.toPx()), Offset(size.width, midY + 10.dp.toPx()), 1.5.dp.toPx())
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = NoiseFilterController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as NoiseFilterController
        val state by ctrl.uiState.collectAsState()
        val f = if (state.flankerPointsLeft) "‹" else "›"
        val c = if (state.centerPointsLeft) "←" else "→"

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (state.showBanner && state.showBannerTop) {
                GlowPill(state.distractorBanner, MindyColors.SignalCoral)
            } else {
                Spacer(Modifier.height(28.dp))
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ObsidianCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    cornerRadius = 22.dp,
                    borderColor = when (state.lastCorrect) {
                        true -> MindyColors.LogicEmerald.copy(alpha = 0.55f)
                        false -> MindyColors.SignalCoral.copy(alpha = 0.7f)
                        null -> MindyColors.Hairline
                    },
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        val pairs = state.flankerPairs.coerceIn(1, 4)
                        val flankerStr = List(pairs) { f }.joinToString(if (pairs >= 4) "" else " ")
                        val flankerSize = when {
                            pairs >= 4 -> 26.sp
                            pairs == 3 -> 32.sp
                            else -> 44.sp
                        }
                        val centerSize = if (pairs >= 4) 50.sp else 62.sp
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (pairs >= 4) 6.dp else 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(flankerStr, fontSize = flankerSize, maxLines = 1, softWrap = false, color = MindyColors.TextMuted)
                            Text(c, fontSize = centerSize, maxLines = 1, softWrap = false, fontWeight = FontWeight.ExtraBold, color = MindyColors.FocusViolet)
                            Text(flankerStr, fontSize = flankerSize, maxLines = 1, softWrap = false, color = MindyColors.TextMuted)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                EllipticalContactShadow(width = 220.dp, height = 22.dp)
            }

            if (state.showBanner && !state.showBannerTop) {
                GlowPill(state.distractorBanner, MindyColors.MemoryAmber)
            } else {
                Spacer(Modifier.height(28.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                listOf("← LEFT" to true, "RIGHT →" to false).forEach { (lbl, isLeft) ->
                    MachinedTouchPad(
                        accentColor = MindyColors.FocusViolet,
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
