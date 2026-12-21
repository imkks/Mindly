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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private enum class StroopHue(val label: String, val color: Color) {
    CYAN("CYAN", MindyColors.SpeedCyan),
    VIOLET("VIOLET", MindyColors.FocusViolet),
    AMBER("AMBER", MindyColors.MemoryAmber),
    CORAL("CORAL", MindyColors.SignalCoral),
}

private data class StroopUiState(
    val wordHue: StroopHue = StroopHue.CYAN,
    val inkHue: StroopHue = StroopHue.VIOLET,
    val lastCorrect: Boolean? = null,
)

private class ColorInterferenceController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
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

    val uiState = MutableStateFlow(StroopUiState())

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
        val ink = StroopHue.entries.random()
        val incongruentChance = DifficultyCurves.asymptoticApproach(staircase.effectiveSkillLevel, start = 0.40f, ceiling = 0.92f, halfLifeLevels = 5.0f)
        val forceCongruent = congruentCount < 4 && remainingInclThis <= (4 - congruentCount)
        val word = if (!forceCongruent && Random.nextFloat() < incongruentChance) {
            StroopHue.entries.filter { it != ink }.random()
        } else {
            congruentCount++
            ink
        }
        pausedAccumMs = 0L
        trialStartMs = System.currentTimeMillis()
        uiState.value = StroopUiState(wordHue = word, inkHue = ink, lastCorrect = uiState.value.lastCorrect)
        _hudState.value = GameHudState(
            progressLabel = "Trial $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = "Tap the INK COLOR — ignore the word",
        )
    }

    fun selectHue(chosen: StroopHue) {
        if (isPaused || finished) return
        val state = uiState.value
        val rawRt = (System.currentTimeMillis() - trialStartMs - pausedAccumMs).coerceAtLeast(80L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val isIncongruent = state.wordHue != state.inkHue
        val correct = chosen == state.inkHue
        if (correct) sensory.onHit() else sensory.onError()
        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 1550L, floorMs = 520L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(
            TrialEvent(
                isCorrect = correct,
                reactionTimeMs = rt,
                isSwitchTrial = isIncongruent,
                difficultyTier = preTier,
            )
        )
        uiState.value = state.copy(lastCorrect = correct)
        nextTrial()
    }

    private fun finishSession() {
        finished = true
        val stroopCost = TelemetryCalculator.computeSwitchCostMs(trials)
        _summary.value = GameSummary(
            gameId = GameId.COLOR_INTERFERENCE,
            modeLabel = "Stroop Color-Word",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Stroop Interference Cost",
            customMetricValue = stroopCost?.let { "$it ms" } ?: "—",
        )
    }
}

class ColorInterferencePlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.COLOR_INTERFERENCE
    override val title = "Color Interference"
    override val category = CognitiveCategory.FOCUS
    override val accentColor = MindyColors.FocusViolet
    override val instructionSummary =
        "Color words appear in mismatched ink. Suppress the urge to read the word and tap the button matching the INK COLOR."
    override val modes = listOf(
        GameModeOption("stroop", "Stroop Color-Word", "Measures exact interference penalty (ms) on conflict trials."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val conflictPct = (DifficultyCurves.asymptoticApproach(skillLevel, 0.40f, 0.92f, 5.0f) * 100f).roundToInt()
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 1550L, 520L, 5.5f)
        return listOf(
            ParameterStat("Conflict rate", "$conflictPct%"),
            ParameterStat("Target pace", "$pace ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawCircle(MindyColors.SpeedCyan, 7.dp.toPx(), Offset(size.width * 0.25f, size.height * 0.42f))
            drawCircle(MindyColors.SignalCoral, 7.dp.toPx(), Offset(size.width * 0.75f, size.height * 0.42f))
            drawCircle(MindyColors.MemoryAmber, 7.dp.toPx(), Offset(size.width * 0.5f, size.height * 0.72f))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = ColorInterferenceController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as ColorInterferenceController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ObsidianCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    cornerRadius = 22.dp,
                    borderColor = when (state.lastCorrect) {
                        true -> MindyColors.LogicEmerald.copy(alpha = 0.55f)
                        false -> MindyColors.SignalCoral.copy(alpha = 0.7f)
                        null -> MindyColors.Hairline
                    },
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = state.wordHue.label,
                            fontSize = 52.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = state.inkHue.color,
                            letterSpacing = 2.sp,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                EllipticalContactShadow(width = 220.dp, height = 22.dp)
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StroopHue.entries.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { hue ->
                            MachinedTouchPad(
                                accentColor = hue.color,
                                onClick = { ctrl.selectHue(hue) },
                                modifier = Modifier.weight(1f),
                                height = 64.dp,
                                cornerRadius = 16.dp,
                            ) {
                                Text(hue.label, fontWeight = FontWeight.Bold, color = hue.color)
                            }
                        }
                    }
                }
            }
        }
    }
}
