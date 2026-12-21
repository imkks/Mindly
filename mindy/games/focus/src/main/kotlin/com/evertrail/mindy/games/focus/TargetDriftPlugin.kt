package com.evertrail.mindy.games.focus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.ObsidianCard
import com.evertrail.mindy.core.neuro.AdaptiveStaircase
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.DifficultyCurves
import com.evertrail.mindy.core.neuro.GameId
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
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private data class PursuitUiState(
    val targetX: Float = 0.5f,
    val targetY: Float = 0.5f,
    val radiusNorm: Float = 0.140f,
    val fingerX: Float? = null,
    val fingerY: Float? = null,
    val onTarget: Boolean = false,
    val decoyAngle: Float = 0f,
    val elapsedSec: Float = 0f,
    val onTargetPct: Int = 100,
)

private class TargetDriftController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val durationSec = 22f
    private var elapsed = 0f
    private var phase = 0f
    private var onTargetSec = 0f
    private var windowElapsed = 0f
    private var windowOnTargetSec = 0f
    private var isRunning = false
    private var isPaused = false
    private var wasOnTarget = false
    private var canvasW = 1f
    private var canvasH = 1f
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(PursuitUiState())

    override fun start() {
        elapsed = 0f
        phase = 0f
        onTargetSec = 0f
        windowElapsed = 0f
        windowOnTargetSec = 0f
        trials.clear()
        isRunning = true
        isPaused = false
    }

    override fun pause() { isPaused = true }
    override fun resume() { isPaused = false }
    override fun stop() { isRunning = false; scope.cancel() }

    fun updateSize(w: Float, h: Float) {
        canvasW = w.coerceAtLeast(1f)
        canvasH = h.coerceAtLeast(1f)
    }

    fun updateFinger(pos: Offset?) {
        uiState.value = uiState.value.copy(
            fingerX = pos?.let { (it.x / canvasW).coerceIn(0f, 1f) },
            fingerY = pos?.let { (it.y / canvasH).coerceIn(0f, 1f) },
        )
    }

    fun stepFrame(dtSec: Float) {
        if (!isRunning || isPaused) return
        val dt = dtSec.coerceIn(0f, 0.05f)
        elapsed += dt
        val skill = staircase.effectiveSkillLevel
        val speed = DifficultyCurves.asymptoticApproach(skill, start = 0.40f, ceiling = 1.35f, halfLifeLevels = 5.5f)
        // Integrate phase continuously & ramp harmonic smoothly so orb never teleports
        phase += dt * speed
        val harmonicAmp = ((skill - 3.5f) / 2.5f).coerceIn(0f, 1f) * 0.06f
        val harmonic = harmonicAmp * sin(phase * 3.1f)
        val tx = (0.5f + 0.34f * sin(phase * 1.3f) + harmonic).coerceIn(0.12f, 0.88f)
        val ty = (0.5f + 0.30f * sin(phase * 1.9f + 0.7f) - harmonic).coerceIn(0.12f, 0.88f)

        val fx = uiState.value.fingerX
        val fy = uiState.value.fingerY
        val radiusNorm = DifficultyCurves.asymptoticApproach(skill, start = 0.140f, ceiling = 0.080f, halfLifeLevels = 6.0f)
        // Aspect-corrected pixel circle matching drawn capture ring
        val minDim = minOf(canvasW, canvasH)
        val targetRPx = minDim * radiusNorm
        val onTarget = fx != null && fy != null &&
            hypot((fx - tx) * canvasW, (fy - ty) * canvasH) <= targetRPx

        if (onTarget) {
            onTargetSec += dt
            windowOnTargetSec += dt
        }
        windowElapsed += dt
        if (wasOnTarget && !onTarget && elapsed > 1.0f) sensory.haptics.rhythmPulse()
        wasOnTarget = onTarget

        if (windowElapsed >= 2.0f) {
            val windowOk = (windowOnTargetSec / windowElapsed) >= 0.72f
            val tierBefore = staircase.currentTier
            staircase.recordTrial(windowOk)
            trials.add(TrialEvent(isCorrect = windowOk, reactionTimeMs = 1L, difficultyTier = tierBefore))
            windowElapsed = 0f
            windowOnTargetSec = 0f
        }

        val pct = if (elapsed > 0.1f) ((onTargetSec / elapsed) * 100f).roundToInt().coerceIn(0, 100) else 100
        uiState.value = uiState.value.copy(
            targetX = tx,
            targetY = ty,
            radiusNorm = radiusNorm,
            onTarget = onTarget,
            decoyAngle = elapsed * 1.2f,
            elapsedSec = elapsed,
            onTargetPct = pct,
        )
        _hudState.value = GameHudState(
            progressLabel = "${(durationSec - elapsed).coerceAtLeast(0f).roundToInt()}s left  •  $pct%",
            progressFraction = (elapsed / durationSec).coerceIn(0f, 1f),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = pct,
            statusHint = "Hold finger inside the drifting violet orb",
        )

        if (elapsed >= durationSec) {
            isRunning = false
            val finalAcc = (onTargetSec / durationSec).coerceIn(0f, 1f)
            _summary.value = GameSummary(
                gameId = GameId.TARGET_DRIFT,
                modeLabel = "Smooth Pursuit",
                accuracy = finalAcc,
                medianRtMs = 0L,
                endTier = staircase.currentTier,
                endSkillLevel = staircase.skillLevel,
                trials = trials.toList(),
                customMetricLabel = "Time On Target",
                customMetricValue = "${(finalAcc * 100f).roundToInt()}%",
            )
        }
    }
}

class TargetDriftPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.TARGET_DRIFT
    override val title = "Target Drift"
    override val category = CognitiveCategory.FOCUS
    override val accentColor = MindyColors.FocusViolet
    override val instructionSummary =
        "Touch and drag continuously to keep your finger locked inside the smoothly drifting violet orb for 22 seconds."
    override val modes = listOf(
        GameModeOption("pursuit", "Smooth Pursuit", "Continuous pursuit-rotor tracking amidst decoy motion."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val speed = DifficultyCurves.asymptoticApproach(skillLevel, 0.40f, 1.35f, 5.5f)
        val zonePct = (DifficultyCurves.asymptoticApproach(skillLevel, 0.140f, 0.080f, 6.0f) * 100f).roundToInt()
        return listOf(
            ParameterStat("Orb speed", String.format(Locale.US, "%.2f×", speed)),
            ParameterStat("Capture ring", "$zonePct%"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val c = Offset(size.width * 0.52f, size.height * 0.5f)
            drawCircle(MindyColors.FocusViolet.copy(alpha = 0.25f), size.minDimension * 0.36f, c, style = Stroke(2.dp.toPx()))
            drawCircle(MindyColors.FocusViolet, 6.dp.toPx(), c)
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = TargetDriftController(staircase, sensory)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as TargetDriftController
        val state by ctrl.uiState.collectAsState()

        LaunchedEffect(ctrl) {
            var last = 0L
            while (true) {
                withFrameNanos { nanos ->
                    if (last != 0L) ctrl.stepFrame((nanos - last) / 1_000_000_000f)
                    last = nanos
                }
            }
        }

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ObsidianCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                cornerRadius = 22.dp,
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(ctrl) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val active = event.changes.firstOrNull { it.pressed }
                                    ctrl.updateFinger(active?.position)
                                }
                            }
                        },
                ) {
                    ctrl.updateSize(size.width, size.height)
                    // Subtle decoy dots
                    for (i in 0 until 4) {
                        val a = state.decoyAngle + i * 1.57f
                        val dx = size.width * (0.5f + 0.36f * cos(a))
                        val dy = size.height * (0.5f + 0.34f * sin(a * 0.8f))
                        drawCircle(MindyColors.Hairline, 6.dp.toPx(), Offset(dx, dy))
                    }

                    val tc = Offset(state.targetX * size.width, state.targetY * size.height)
                    val targetR = size.minDimension * state.radiusNorm
                    val color = if (state.onTarget) MindyColors.LogicEmerald else MindyColors.FocusViolet
                    drawCircle(color.copy(alpha = 0.22f), targetR * 1.2f, tc)
                    drawCircle(color, targetR, tc, style = Stroke(3.dp.toPx()))
                    drawCircle(color, 10.dp.toPx(), tc)

                    state.fingerX?.let { fx ->
                        state.fingerY?.let { fy ->
                            drawCircle(
                                MindyColors.TextPrimary.copy(alpha = 0.7f),
                                10.dp.toPx(),
                                Offset(fx * size.width, fy * size.height),
                                style = Stroke(2.dp.toPx()),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            EllipticalContactShadow(width = 220.dp, height = 24.dp)
        }
    }
}
