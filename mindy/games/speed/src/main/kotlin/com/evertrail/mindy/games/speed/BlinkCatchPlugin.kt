package com.evertrail.mindy.games.speed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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

private enum class BlinkPhase { FIXATE, FLASH, MASK, ANSWER, FEEDBACK }

private data class BlinkUiState(
    val phase: BlinkPhase = BlinkPhase.FIXATE,
    val leftDots: Set<Int> = emptySet(),
    val rightDots: Set<Int> = emptySet(),
    val exposureMs: Long = 160L,
    val lastCorrect: Boolean? = null,
    val isMirrorMode: Boolean = false,
)

private class BlinkCatchController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isMirror = modeId == "mirror"
    private val totalTrials = 16
    private var currentTrial = 0
    private var isMatch = true
    private var bestExposureMs: Long? = null
    private var answerStartMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private var job: Job? = null
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(BlinkUiState(isMirrorMode = isMirror))

    override fun start() {
        currentTrial = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        bestExposureMs = null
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
        when (uiState.value.phase) {
            BlinkPhase.ANSWER -> pausedAccumMs += delta
            BlinkPhase.FEEDBACK -> nextTrial()
            BlinkPhase.FIXATE, BlinkPhase.FLASH, BlinkPhase.MASK -> launchTrialSequence(uiState.value.exposureMs, countForCurrentSkill())
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun countForCurrentSkill(): Int =
        DifficultyCurves.bandedInt(staircase.effectiveSkillLevel, floatArrayOf(3.0f, 6.8f), intArrayOf(3, 4, 5))

    private fun rotate90(dots: Set<Int>): Set<Int> = dots.map { idx ->
        val r = idx / 3
        val c = idx % 3
        val nr = c
        val nc = 2 - r
        nr * 3 + nc
    }.toSet()

    private fun launchTrialSequence(exposure: Long, count: Int) {
        val left = (0 until 9).shuffled().take(count).toSet()
        isMatch = Random.nextBoolean()
        val expectedRight = if (isMirror) rotate90(left) else left
        val right = if (isMatch) {
            expectedRight
        } else {
            val mutated = expectedRight.toMutableSet()
            mutated.randomOrNull()?.let { mutated.remove(it) }
            (0 until 9).filter { it !in expectedRight }.randomOrNull()?.let { mutated.add(it) }
            mutated
        }
        pausedAccumMs = 0L
        uiState.value = BlinkUiState(
            phase = BlinkPhase.FIXATE,
            leftDots = left,
            rightDots = right,
            exposureMs = exposure,
            isMirrorMode = isMirror,
        )
        updateHud(if (isMirror) "Ready — match means 90° rotated!" else "Ready — tachistoscopic flash!")

        job?.cancel()
        job = scope.launch {
            delay(480L)
            if (isPaused || finished) return@launch
            uiState.value = uiState.value.copy(phase = BlinkPhase.FLASH)
            sensory.haptics.rhythmPulse()
            delay(exposure)
            if (isPaused || finished) return@launch
            uiState.value = uiState.value.copy(phase = BlinkPhase.MASK)
            delay(160L)
            if (isPaused || finished) return@launch
            answerStartMs = System.currentTimeMillis()
            pausedAccumMs = 0L
            uiState.value = uiState.value.copy(phase = BlinkPhase.ANSWER)
            updateHud("Captured at $exposure ms — Match or Different?")
        }
    }

    private fun nextTrial() {
        if (isPaused || finished) return
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        currentTrial++
        val skill = staircase.effectiveSkillLevel
        val exposure = DifficultyCurves.asymptoticDecayMs(skill, startMs = 360L, floorMs = 40L, halfLifeLevels = 4.6f)
        launchTrialSequence(exposure, countForCurrentSkill())
    }

    fun respond(userSaysMatch: Boolean) {
        val state = uiState.value
        if (state.phase != BlinkPhase.ANSWER || isPaused || finished) return
        val rawRt = (System.currentTimeMillis() - answerStartMs - pausedAccumMs).coerceAtLeast(80L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val correct = userSaysMatch == isMatch
        if (correct) {
            sensory.onHit()
            val prev = bestExposureMs
            if (prev == null || state.exposureMs < prev) bestExposureMs = state.exposureMs
        } else {
            sensory.onError()
        }
        val preTier = staircase.currentTier
        val baseTargetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 1800L, floorMs = 600L, halfLifeLevels = 6.0f)
        val targetRt = if (isMirror) baseTargetRt + 350L else baseTargetRt
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = preTier))
        uiState.value = state.copy(phase = BlinkPhase.FEEDBACK, lastCorrect = correct)
        updateHud(if (correct) "Captured! (${state.exposureMs} ms)" else "Missed at ${state.exposureMs} ms")
        job?.cancel()
        job = scope.launch {
            delay(650L)
            if (isPaused || finished) return@launch
            nextTrial()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Flash $currentTrial / $totalTrials",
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
            gameId = GameId.BLINK_CATCH,
            modeLabel = if (isMirror) "Mirror Axis (90°)" else "Tachistoscopic Match",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Best Exposure Captured",
            customMetricValue = bestExposureMs?.let { "$it ms" } ?: "—",
        )
    }
}

class BlinkCatchPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.BLINK_CATCH
    override val title = "Blink Catch"
    override val category = CognitiveCategory.SPEED
    override val accentColor = MindyColors.SpeedCyan
    override val instructionSummary =
        "Two 3×3 dot patterns flash for an instant (360 ms → 40 ms) then disappear behind a noise mask. Decide whether they matched — or in Mirror Axis mode, whether the right is a 90° rotation."
    override val modes = listOf(
        GameModeOption("direct", "Tachistoscopic Match", "Direct sub-100ms masked pattern recognition."),
        GameModeOption("mirror", "Mirror Axis (90°)", "Right pattern counts as MATCH if rotated 90° clockwise."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val exposure = DifficultyCurves.asymptoticDecayMs(skillLevel, 360L, 40L, 4.6f)
        val dots = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(3.0f, 6.8f), intArrayOf(3, 4, 5))
        return listOf(
            ParameterStat("Mode", if (modeId == "mirror") "Mirror 90°" else "Direct"),
            ParameterStat("Exposure", "$exposure ms"),
            ParameterStat("Pattern dots", "$dots"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawLine(MindyColors.SpeedCyan.copy(alpha = 0.4f), Offset(0f, size.height * 0.25f), Offset(size.width, size.height * 0.25f), 2.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(MindyColors.SpeedCyan, 5.dp.toPx(), Offset(size.width * 0.28f, size.height * 0.6f))
            drawCircle(MindyColors.SpeedCyan, 5.dp.toPx(), Offset(size.width * 0.72f, size.height * 0.6f))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = BlinkCatchController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as BlinkCatchController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BlinkGridCard(state.phase, state.leftDots, state.lastCorrect, Modifier.weight(1f))
                    BlinkGridCard(state.phase, state.rightDots, state.lastCorrect, Modifier.weight(1f))
                }
                Spacer(Modifier.height(14.dp))
                EllipticalContactShadow(width = 260.dp, height = 22.dp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                MachinedTouchPad(
                    accentColor = MindyColors.SignalCoral,
                    onClick = { ctrl.respond(false) },
                    modifier = Modifier.weight(1f),
                    height = 68.dp,
                    enabled = state.phase == BlinkPhase.ANSWER,
                    cornerRadius = 20.dp,
                ) {
                    Text(
                        text = "DIFFERENT",
                        fontWeight = FontWeight.Bold,
                        color = MindyColors.SignalCoral,
                        letterSpacing = 1.sp,
                    )
                }
                MachinedTouchPad(
                    accentColor = MindyColors.SpeedCyan,
                    onClick = { ctrl.respond(true) },
                    modifier = Modifier.weight(1f),
                    height = 68.dp,
                    enabled = state.phase == BlinkPhase.ANSWER,
                    cornerRadius = 20.dp,
                ) {
                    Text(
                        text = "MATCH",
                        fontWeight = FontWeight.Bold,
                        color = MindyColors.SpeedCyan,
                        letterSpacing = 1.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun BlinkGridCard(
    phase: BlinkPhase,
    dots: Set<Int>,
    lastCorrect: Boolean?,
    modifier: Modifier = Modifier,
) {
    ObsidianCard(
        modifier = modifier.aspectRatio(1f),
        cornerRadius = 22.dp,
        borderColor = when {
            phase == BlinkPhase.FEEDBACK && lastCorrect == true -> MindyColors.LogicEmerald
            phase == BlinkPhase.FEEDBACK && lastCorrect == false -> MindyColors.SignalCoral
            else -> MindyColors.Hairline
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MindyColors.SpeedCyan.copy(alpha = if (phase == BlinkPhase.FLASH) 0.09f else 0.02f),
                            Color.Transparent,
                        ),
                    ),
                ),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
            ) {
                val step = size.width / 2f
                val socketRadius = 12.dp.toPx()
                for (r in 0..2) {
                    for (c in 0..2) {
                        val idx = r * 3 + c
                        val center = Offset(c * step, r * step)
                        // Recessed machined dot socket
                        drawCircle(MindyColors.AbyssalDeep, socketRadius, center)
                        drawCircle(
                            brush = Brush.verticalGradient(
                                listOf(MindyColors.Hairline, MindyColors.MetallicSilver.copy(alpha = 0.24f)),
                            ),
                            radius = socketRadius,
                            center = center,
                            style = Stroke(width = 1.dp.toPx()),
                        )

                        when (phase) {
                            BlinkPhase.FLASH, BlinkPhase.FEEDBACK -> {
                                if (idx in dots) {
                                    val dotRadius = 9.dp.toPx()
                                    drawCircle(
                                        color = MindyColors.SpeedCyan.copy(alpha = 0.26f),
                                        radius = 15.dp.toPx(),
                                        center = center,
                                    )
                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colorStops = arrayOf(
                                                0.0f to MindyColors.TextPrimary,
                                                0.38f to MindyColors.SpeedCyan,
                                                1.0f to MindyColors.SpeedCyan.copy(alpha = 0.85f),
                                            ),
                                            center = Offset(center.x - dotRadius * 0.25f, center.y - dotRadius * 0.25f),
                                            radius = dotRadius * 1.25f,
                                        ),
                                        radius = dotRadius,
                                        center = center,
                                    )
                                } else {
                                    drawCircle(MindyColors.Hairline.copy(alpha = 0.55f), 2.5.dp.toPx(), center)
                                }
                            }
                            BlinkPhase.MASK -> {
                                val maskHalf = 8.dp.toPx()
                                drawRoundRect(
                                    color = MindyColors.MetallicSilver.copy(alpha = 0.34f),
                                    topLeft = Offset(center.x - maskHalf, center.y - maskHalf),
                                    size = Size(maskHalf * 2f, maskHalf * 2f),
                                    cornerRadius = CornerRadius(4.dp.toPx()),
                                )
                            }
                            else -> drawCircle(MindyColors.MetallicSilver.copy(alpha = 0.22f), 2.5.dp.toPx(), center)
                        }
                    }
                }
            }
        }
    }
}
