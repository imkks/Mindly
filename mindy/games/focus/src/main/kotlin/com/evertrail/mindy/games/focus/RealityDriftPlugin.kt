package com.evertrail.mindy.games.focus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.GlowPill
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.MindyPrimaryButton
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private enum class IllusionType(val label: String) {
    MULLER_LYER("MÜLLER-LYER"),
    EBBINGHAUS("EBBINGHAUS"),
    PONZO("PONZO"),
}

private data class RealityUiState(
    val illusion: IllusionType = IllusionType.MULLER_LYER,
    val refValue: Float = 0.55f, // 0.35..0.75 normalized
    val sliderValue: Float = 0.42f,
    val strippedReveal: Boolean = false,
    val lastBiasPct: Int? = null,
)

private class RealityDriftController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTrials = 8
    private var currentTrial = 0
    private var startMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private var job: Job? = null
    private val illusionQueue = mutableListOf<IllusionType>()
    private val biasOffsets = mutableListOf<Float>()
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(RealityUiState())

    override fun start() {
        currentTrial = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        illusionQueue.clear()
        biasOffsets.clear()
        trials.clear()
        nextTrial()
    }

    override fun pause() {
        if (isPaused || finished) return
        isPaused = true
        pauseStartMs = System.currentTimeMillis()
        job?.cancel()
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        val delta = if (pauseStartMs > 0L) (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L) else 0L
        pauseStartMs = 0L
        if (uiState.value.strippedReveal) {
            nextTrial()
        } else {
            pausedAccumMs += delta
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun nextIllusion(): IllusionType {
        if (illusionQueue.isEmpty()) {
            illusionQueue.addAll(IllusionType.entries.shuffled())
        }
        return illusionQueue.removeAt(0)
    }

    private fun nextTrial() {
        if (isPaused || finished) return
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        val illusion = nextIllusion()
        currentTrial++
        val ref = 0.46f + Random.nextFloat() * 0.22f
        val startSlider = (0.30f + Random.nextFloat() * 0.48f).coerceIn(0.25f, 0.85f)
        pausedAccumMs = 0L
        startMs = System.currentTimeMillis()
        uiState.value = RealityUiState(illusion = illusion, refValue = ref, sliderValue = startSlider)
        updateHud("Match the adjustable shape to the reference objectively!")
    }

    fun updateSlider(v: Float) {
        if (uiState.value.strippedReveal || isPaused || finished) return
        uiState.value = uiState.value.copy(sliderValue = v.coerceIn(0.25f, 0.85f))
    }

    fun lockEstimate() {
        val state = uiState.value
        if (state.strippedReveal || isPaused || finished) return
        val rawRt = (System.currentTimeMillis() - startMs - pausedAccumMs).coerceAtLeast(150L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val errPct = if (state.illusion == IllusionType.EBBINGHAUS) {
            val refNorm = 0.5f + 0.5f * state.refValue
            val usrNorm = 0.5f + 0.5f * state.sliderValue
            (abs(usrNorm - refNorm) / refNorm) * 100f
        } else {
            (abs(state.sliderValue - state.refValue) / state.refValue) * 100f
        }
        biasOffsets.add(errPct)
        val skill = staircase.effectiveSkillLevel
        val preTier = staircase.currentTier
        val tolerancePct = DifficultyCurves.asymptoticApproach(skill, start = 16.0f, ceiling = 2.5f, halfLifeLevels = 5.0f)
        val accurate = errPct <= tolerancePct
        if (accurate) sensory.onHit() else sensory.onError()
        val targetRt = DifficultyCurves.asymptoticDecayMs(skill, startMs = 9000L, floorMs = 3200L, halfLifeLevels = 6.0f)
        staircase.recordTrial(accurate, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.25f)
        trials.add(TrialEvent(isCorrect = accurate, reactionTimeMs = rt, difficultyTier = preTier))
        uiState.value = state.copy(strippedReveal = true, lastBiasPct = errPct.roundToInt())
        updateHud("Context stripped — bias offset: ${errPct.roundToInt()}%")

        job?.cancel()
        job = scope.launch {
            delay(1300L)
            if (isPaused || finished) return@launch
            nextTrial()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Calibration $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        val meanBias = if (biasOffsets.isEmpty()) 0 else biasOffsets.average().roundToInt()
        _summary.value = GameSummary(
            gameId = GameId.REALITY_DRIFT,
            modeLabel = "Metacognitive Calibration",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Mean Bias Offset",
            customMetricValue = "$meanBias%",
        )
    }
}

class RealityDriftPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.REALITY_DRIFT
    override val title = "Reality Drift"
    override val category = CognitiveCategory.FOCUS
    override val accentColor = MindyColors.FocusViolet
    override val instructionSummary =
        "Visual illusions distort perception automatically — adjust the slider until both targets match objectively, then watch the context strip away to see your exact bias!"
    override val modes = listOf(
        GameModeOption("bias", "Metacognitive Calibration", "Müller-Lyer, Ebbinghaus & Ponzo strip-away reveals."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val tol = DifficultyCurves.asymptoticApproach(skillLevel, 16.0f, 2.5f, 5.0f)
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 9000L, 3200L, 6.0f) / 1000f
        return listOf(
            ParameterStat("Tolerance", "±${String.format(Locale.US, "%.1f", tol)}%"),
            ParameterStat("Target pace", "${String.format(Locale.US, "%.1f", pace)}s"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val y1 = size.height * 0.35f
            val y2 = size.height * 0.65f
            drawLine(MindyColors.FocusViolet, Offset(size.width * 0.2f, y1), Offset(size.width * 0.8f, y1), 2.5.dp.toPx(), cap = StrokeCap.Round)
            drawLine(MindyColors.SpeedCyan, Offset(size.width * 0.2f, y2), Offset(size.width * 0.8f, y2), 2.5.dp.toPx(), cap = StrokeCap.Round)
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = RealityDriftController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as RealityDriftController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            GlowPill(
                text = if (state.strippedReveal) "${state.illusion.label} • CONTEXT STRIPPED" else state.illusion.label,
                accentColor = if (state.strippedReveal) MindyColors.LogicEmerald else MindyColors.FocusViolet,
                selected = true,
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ObsidianCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    cornerRadius = 22.dp,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                    val w = size.width
                    val h = size.height
                    val showContext = !state.strippedReveal

                    when (state.illusion) {
                        IllusionType.MULLER_LYER -> {
                            val refLen = w * state.refValue * 0.85f
                            val usrLen = w * state.sliderValue * 0.85f
                            val yTop = h * 0.34f
                            val yBot = h * 0.68f
                            val x0Top = (w - refLen) / 2f
                            val x1Top = x0Top + refLen
                            val x0Bot = (w - usrLen) / 2f
                            val x1Bot = x0Bot + usrLen
                            drawLine(MindyColors.FocusViolet, Offset(x0Top, yTop), Offset(x1Top, yTop), 4.dp.toPx(), cap = StrokeCap.Round)
                            drawLine(MindyColors.SpeedCyan, Offset(x0Bot, yBot), Offset(x1Bot, yBot), 4.dp.toPx(), cap = StrokeCap.Round)
                            if (showContext) {
                                val fin = 24.dp.toPx()
                                // Inward fins make top line look shorter
                                drawLine(MindyColors.TextMuted, Offset(x0Top, yTop), Offset(x0Top - fin, yTop - fin * 0.65f), 2.5.dp.toPx())
                                drawLine(MindyColors.TextMuted, Offset(x0Top, yTop), Offset(x0Top - fin, yTop + fin * 0.65f), 2.5.dp.toPx())
                                drawLine(MindyColors.TextMuted, Offset(x1Top, yTop), Offset(x1Top + fin, yTop - fin * 0.65f), 2.5.dp.toPx())
                                drawLine(MindyColors.TextMuted, Offset(x1Top, yTop), Offset(x1Top + fin, yTop + fin * 0.65f), 2.5.dp.toPx())
                                // Outward fins on bottom line
                                drawLine(MindyColors.TextMuted, Offset(x0Bot, yBot), Offset(x0Bot + fin, yBot - fin * 0.65f), 2.5.dp.toPx())
                                drawLine(MindyColors.TextMuted, Offset(x0Bot, yBot), Offset(x0Bot + fin, yBot + fin * 0.65f), 2.5.dp.toPx())
                                drawLine(MindyColors.TextMuted, Offset(x1Bot, yBot), Offset(x1Bot - fin, yBot - fin * 0.65f), 2.5.dp.toPx())
                                drawLine(MindyColors.TextMuted, Offset(x1Bot, yBot), Offset(x1Bot - fin, yBot + fin * 0.65f), 2.5.dp.toPx())
                            }
                        }

                        IllusionType.EBBINGHAUS -> {
                            val cLeft = Offset(w * 0.26f, h * 0.5f)
                            val cRight = Offset(w * 0.74f, h * 0.5f)
                            val baseMaxR = w * 0.095f
                            val refR = baseMaxR * (0.5f + 0.5f * state.refValue)
                            val usrR = baseMaxR * (0.5f + 0.5f * state.sliderValue)
                            drawCircle(MindyColors.FocusViolet, refR, cLeft)
                            drawCircle(MindyColors.SpeedCyan, usrR, cRight)
                            if (showContext) {
                                val bigRingR = w * 0.052f
                                val smallRingR = w * 0.020f
                                val bigOrbit = refR + bigRingR + w * 0.032f
                                val smallOrbit = usrR + smallRingR + w * 0.028f
                                for (i in 0 until 6) {
                                    val ang = (i * 60.0) * PI / 180.0
                                    val lPos = Offset(cLeft.x + bigOrbit * cos(ang).toFloat(), cLeft.y + bigOrbit * sin(ang).toFloat())
                                    val rPos = Offset(cRight.x + smallOrbit * cos(ang).toFloat(), cRight.y + smallOrbit * sin(ang).toFloat())
                                    drawCircle(MindyColors.TextMuted.copy(alpha = 0.45f), bigRingR, lPos, style = Stroke(2.dp.toPx()))
                                    drawCircle(MindyColors.TextMuted.copy(alpha = 0.45f), smallRingR, rPos, style = Stroke(2.dp.toPx()))
                                }
                            }
                        }

                        IllusionType.PONZO -> {
                            if (showContext) {
                                drawLine(MindyColors.TextMuted.copy(alpha = 0.5f), Offset(w * 0.36f, h * 0.12f), Offset(w * 0.08f, h * 0.90f), 2.dp.toPx())
                                drawLine(MindyColors.TextMuted.copy(alpha = 0.5f), Offset(w * 0.64f, h * 0.12f), Offset(w * 0.92f, h * 0.90f), 2.dp.toPx())
                            }
                            val refLen = w * state.refValue * 0.58f
                            val usrLen = w * state.sliderValue * 0.58f
                            drawLine(MindyColors.FocusViolet, Offset((w - refLen) / 2f, h * 0.30f), Offset((w + refLen) / 2f, h * 0.30f), 5.dp.toPx(), cap = StrokeCap.Round)
                            drawLine(MindyColors.SpeedCyan, Offset((w - usrLen) / 2f, h * 0.72f), Offset((w + usrLen) / 2f, h * 0.72f), 5.dp.toPx(), cap = StrokeCap.Round)
                        }
                    }
                    }
                }
                Spacer(Modifier.height(8.dp))
                EllipticalContactShadow(width = 220.dp, height = 22.dp)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Adjust cyan shape to match violet reference", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = state.sliderValue,
                    onValueChange = { ctrl.updateSlider(it) },
                    valueRange = 0.25f..0.85f,
                    colors = SliderDefaults.colors(
                        thumbColor = MindyColors.SpeedCyan,
                        activeTrackColor = MindyColors.SpeedCyan,
                    ),
                )
                MindyPrimaryButton(
                    text = "LOCK & STRIP CONTEXT",
                    accentColor = MindyColors.FocusViolet,
                    useHyperAmberGradient = true,
                    height = 52.dp,
                    enabled = !state.strippedReveal,
                    onClick = { ctrl.lockEstimate() },
                )
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}
