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
import androidx.compose.ui.graphics.StrokeCap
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
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private data class LeadLineUiState(
    val leftRailX: Float = 0.25f,
    val rightRailX: Float = 0.75f,
    val leftPhase: Float = 0f,
    val rightPhase: Float = 1.4f,
    val railSpeed: Float = 0.60f,
    val divergence: Float = 1.45f,
    val laneTol: Float = 0.130f,
    val leftThumbX: Float? = null,
    val rightThumbX: Float? = null,
    val leftOnTrack: Boolean = false,
    val rightOnTrack: Boolean = false,
    val elapsedSec: Float = 0f,
    val combinedPct: Int = 100,
)

private class LeadLineController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val durationSec = 20f
    private var elapsed = 0f
    private var goodSec = 0f
    private var windowElapsed = 0f
    private var windowBothSec = 0f
    private var leftPhase = 0f
    private var rightPhase = 1.4f
    private var isRunning = false
    private var isPaused = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(LeadLineUiState())

    override fun start() {
        elapsed = 0f
        goodSec = 0f
        windowElapsed = 0f
        windowBothSec = 0f
        leftPhase = 0f
        rightPhase = 1.4f
        trials.clear()
        isRunning = true
        isPaused = false
    }

    override fun pause() { isPaused = true }
    override fun resume() { isPaused = false }
    override fun stop() { isRunning = false; scope.cancel() }

    fun updateTouches(leftNormX: Float?, rightNormX: Float?) {
        uiState.value = uiState.value.copy(leftThumbX = leftNormX, rightThumbX = rightNormX)
    }

    fun stepFrame(dtSec: Float) {
        if (!isRunning || isPaused) return
        val dt = dtSec.coerceIn(0f, 0.05f)
        elapsed += dt
        val skill = staircase.effectiveSkillLevel
        val speed = DifficultyCurves.asymptoticApproach(skill, start = 0.60f, ceiling = 1.85f, halfLifeLevels = 5.5f)
        val laneTol = DifficultyCurves.asymptoticApproach(skill, start = 0.130f, ceiling = 0.068f, halfLifeLevels = 6.0f)
        val divergence = DifficultyCurves.asymptoticApproach(skill, start = 1.45f, ceiling = 2.05f, halfLifeLevels = 6.0f)

        // Integrate phases incrementally so skill updates never teleport targets
        leftPhase += dt * speed * 1.25f
        rightPhase += dt * speed * divergence
        val leftX = 0.25f + 0.14f * sin(leftPhase)
        val rightX = 0.75f + 0.14f * sin(rightPhase)

        val lThumb = uiState.value.leftThumbX
        val rThumb = uiState.value.rightThumbX
        val lOk = lThumb != null && abs(lThumb - leftX) <= laneTol
        val rOk = rThumb != null && abs(rThumb - rightX) <= laneTol
        val bothOk = lOk && rOk
        if (bothOk) {
            goodSec += dt
            windowBothSec += dt
        } else if (lOk || rOk) {
            goodSec += dt * 0.45f
            windowBothSec += dt * 0.35f
        }
        windowElapsed += dt

        if (windowElapsed >= 2.0f) {
            val windowOk = (windowBothSec / windowElapsed) >= 0.70f
            val tierBefore = staircase.currentTier
            staircase.recordTrial(windowOk)
            trials.add(TrialEvent(isCorrect = windowOk, reactionTimeMs = 1L, difficultyTier = tierBefore))
            if (!windowOk) sensory.haptics.rhythmPulse()
            windowElapsed = 0f
            windowBothSec = 0f
        }

        val pct = ((goodSec / elapsed.coerceAtLeast(0.1f)) * 100f).roundToInt().coerceIn(0, 100)
        uiState.value = uiState.value.copy(
            leftRailX = leftX,
            rightRailX = rightX,
            leftPhase = leftPhase,
            rightPhase = rightPhase,
            railSpeed = speed,
            divergence = divergence,
            laneTol = laneTol,
            leftOnTrack = lOk,
            rightOnTrack = rOk,
            elapsedSec = elapsed,
            combinedPct = pct,
        )
        _hudState.value = GameHudState(
            progressLabel = "${(durationSec - elapsed).coerceAtLeast(0f).roundToInt()}s left  •  $pct%",
            progressFraction = (elapsed / durationSec).coerceIn(0f, 1f),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = pct,
            statusHint = "Guide BOTH tracks simultaneously with two thumbs",
        )

        if (elapsed >= durationSec) {
            isRunning = false
            val finalAcc = (goodSec / durationSec).coerceIn(0f, 1f)
            _summary.value = GameSummary(
                gameId = GameId.LEAD_LINE,
                modeLabel = "Two-Thumb Tracking",
                accuracy = finalAcc,
                medianRtMs = 0L,
                endTier = staircase.currentTier,
                endSkillLevel = staircase.skillLevel,
                trials = trials.toList(),
                customMetricLabel = "Dual-Track Sync",
                customMetricValue = "${(finalAcc * 100f).roundToInt()}%",
            )
        }
    }
}

class LeadLinePlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.LEAD_LINE
    override val title = "Lead Line"
    override val category = CognitiveCategory.FOCUS
    override val accentColor = MindyColors.FocusViolet
    override val instructionSummary =
        "Use both thumbs simultaneously! Keep your left thumb on the cyan wave and your right thumb on the violet wave for 20 seconds."
    override val modes = listOf(
        GameModeOption("bimanual", "Two-Thumb Tracking", "Independent dual-axis divided attention."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val speed = DifficultyCurves.asymptoticApproach(skillLevel, 0.60f, 1.85f, 5.5f)
        val tolPct = (DifficultyCurves.asymptoticApproach(skillLevel, 0.130f, 0.068f, 6.0f) * 100f).roundToInt()
        return listOf(
            ParameterStat("Wave speed", String.format(Locale.US, "%.2f×", speed)),
            ParameterStat("Lane width", "±$tolPct%"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawLine(MindyColors.SpeedCyan, Offset(size.width * 0.25f, 0f), Offset(size.width * 0.35f, size.height), 3.dp.toPx(), cap = StrokeCap.Round)
            drawLine(MindyColors.FocusViolet, Offset(size.width * 0.75f, 0f), Offset(size.width * 0.65f, size.height), 3.dp.toPx(), cap = StrokeCap.Round)
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = LeadLineController(staircase, sensory)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as LeadLineController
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
                .padding(horizontal = 12.dp, vertical = 12.dp),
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
                                    val active = event.changes.filter { it.pressed }
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val left = active.firstOrNull { it.position.x < w / 2f }?.let { (it.position.x / w).coerceIn(0f, 0.5f) }
                                    val right = active.firstOrNull { it.position.x >= w / 2f }?.let { (it.position.x / w).coerceIn(0.5f, 1f) }
                                    ctrl.updateTouches(left, right)
                                }
                            }
                        },
                ) {
                    val midX = size.width / 2f
                    val controlY = size.height * 0.72f
                    drawLine(MindyColors.Hairline, Offset(midX, 0f), Offset(midX, size.height), 1.dp.toPx())

                    // Draw scrolling guide rails matching exact target phase & divergence
                    val segs = 28
                    for (i in 0 until segs) {
                        val t1 = i.toFloat() / segs
                        val t2 = (i + 1).toFloat() / segs
                        val y1 = size.height * t1
                        val y2 = size.height * t2
                        val lookAhead1 = (controlY / size.height - t1) * 3.0f * state.railSpeed
                        val lookAhead2 = (controlY / size.height - t2) * 3.0f * state.railSpeed
                        val lx1 = size.width * (0.25f + 0.14f * sin(state.leftPhase + lookAhead1 * 1.25f))
                        val lx2 = size.width * (0.25f + 0.14f * sin(state.leftPhase + lookAhead2 * 1.25f))
                        val rx1 = size.width * (0.75f + 0.14f * sin(state.rightPhase + lookAhead1 * state.divergence))
                        val rx2 = size.width * (0.75f + 0.14f * sin(state.rightPhase + lookAhead2 * state.divergence))
                        drawLine(MindyColors.SpeedCyan.copy(alpha = 0.55f), Offset(lx1, y1), Offset(lx2, y2), 4.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(MindyColors.FocusViolet.copy(alpha = 0.55f), Offset(rx1, y1), Offset(rx2, y2), 4.dp.toPx(), cap = StrokeCap.Round)
                    }

                    // Active targets on control line sized to reflect actual lane tolerance
                    val tolPx = size.width * state.laneTol
                    val lc = Offset(state.leftRailX * size.width, controlY)
                    val rc = Offset(state.rightRailX * size.width, controlY)
                    val lCol = if (state.leftOnTrack) MindyColors.LogicEmerald else MindyColors.SpeedCyan
                    val rCol = if (state.rightOnTrack) MindyColors.LogicEmerald else MindyColors.FocusViolet
                    drawCircle(lCol.copy(alpha = 0.16f), tolPx, lc)
                    drawCircle(rCol.copy(alpha = 0.16f), tolPx, rc)
                    drawCircle(lCol, 14.dp.toPx(), lc)
                    drawCircle(rCol, 14.dp.toPx(), rc)

                    // User thumb indicators
                    state.leftThumbX?.let { drawCircle(MindyColors.TextPrimary, 10.dp.toPx(), Offset(it * size.width, controlY)) }
                    state.rightThumbX?.let { drawCircle(MindyColors.TextPrimary, 10.dp.toPx(), Offset(it * size.width, controlY)) }
                }
            }
            Spacer(Modifier.height(8.dp))
            EllipticalContactShadow(width = 220.dp, height = 22.dp)
        }
    }
}
