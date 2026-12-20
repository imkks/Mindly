package com.evertrail.mindy.games.flexibility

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private data class Vec3(val x: Float, val y: Float, val z: Float)

private data class RotateUiState(
    val baseArm: List<Vec3> = emptyList(),
    val optionAArm: List<Vec3> = emptyList(),
    val optionBArm: List<Vec3> = emptyList(),
    val optionAYawDeg: Float = 90f,
    val optionBYawDeg: Float = 90f,
    val answerIsA: Boolean = true,
    val lastFeedback: String = "",
    val lastCorrect: Boolean? = null,
)

private class RotateSolve3DController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val chiralArms = listOf(
        // Handed 3D Shepard-Metzler elbow sculptures (x, y, z) — non-superimposable with their x-mirror!
        listOf(Vec3(-1f, -1f, 0f), Vec3(0f, -1f, 0f), Vec3(0f, 1f, 0f), Vec3(1f, 1f, 0f), Vec3(1f, 1f, 1.3f)),
        listOf(Vec3(-1f, 0f, -1f), Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), Vec3(0f, 1.2f, 1f), Vec3(1.1f, 1.2f, 1f)),
        listOf(Vec3(0f, -1.2f, 0f), Vec3(0f, 0.2f, 0f), Vec3(1.2f, 0.2f, 0f), Vec3(1.2f, 0.2f, 1.2f), Vec3(1.2f, 1.1f, 1.2f)),
    )
    private val totalTrials = 8
    private var currentTrial = 0
    private var startMs = 0L
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(RotateUiState())

    override fun start() {
        currentTrial = 0
        trials.clear()
        nextPuzzle()
    }

    override fun pause() {}
    override fun resume() { startMs = System.currentTimeMillis() }
    override fun stop() { scope.cancel() }

    private fun mirrorX(arm: List<Vec3>): List<Vec3> = arm.map { Vec3(-it.x, it.y, it.z) }

    private fun nextPuzzle() {
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        currentTrial++
        val skill = staircase.effectiveSkillLevel
        val base = chiralArms.random()
        val mirror = mirrorX(base)
        // Start with gentler 40°–65° rotations at Lvl 1, expanding to disorienting 120°–235° rotations at high tiers!
        val anglePool = when {
            skill < 2.2f -> listOf(40f, 55f, 65f)
            skill < 5.0f -> listOf(75f, 105f, 125f)
            skill < 8.0f -> listOf(120f, 150f, 195f)
            else -> listOf(145f, 175f, 210f, 235f)
        }
        val rotYaw = anglePool.random()
        val decYaw = if (skill >= 5.5f) (rotYaw + listOf(-25f, 25f).random()) else rotYaw
        val answerIsA = Random.nextBoolean()
        startMs = System.currentTimeMillis()
        uiState.value = RotateUiState(
            baseArm = base,
            optionAArm = if (answerIsA) base else mirror,
            optionBArm = if (answerIsA) mirror else base,
            optionAYawDeg = if (answerIsA) rotYaw else decYaw,
            optionBYawDeg = if (answerIsA) decYaw else rotYaw,
            answerIsA = answerIsA,
            lastFeedback = uiState.value.lastFeedback,
            lastCorrect = uiState.value.lastCorrect,
        )
        _hudState.value = GameHudState(
            progressLabel = "Model $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = "Which sculpture is the TRUE rotated copy (not mirrored)?",
        )
    }

    fun pick(isOptionA: Boolean) {
        val state = uiState.value
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - startMs, baselineLatencyMs)
        val correct = isOptionA == state.answerIsA
        if (correct) sensory.onHit() else sensory.onError()
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 7000L, floorMs = 2000L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.25f)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = staircase.currentTier))
        uiState.value = state.copy(
            lastCorrect = correct,
            lastFeedback = if (correct) "Exact 3D match!" else "That was the mirror enantiomorph!",
        )
        nextPuzzle()
    }

    private fun finishSession() {
        _summary.value = GameSummary(
            gameId = GameId.ROTATE_SOLVE_3D,
            modeLabel = "3D Wireframe Rotation",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "True Rotations Caught",
            customMetricValue = "${trials.count { it.isCorrect }} / $totalTrials",
        )
    }
}

class RotateSolve3DPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.ROTATE_SOLVE_3D
    override val title = "Rotate & Solve 3D"
    override val category = CognitiveCategory.FLEXIBILITY
    override val accentColor = MindyColors.FlexMagenta
    override val instructionSummary =
        "Compare the glowing 3D arm sculpture on top with the two candidates below. One is a true 3D rotation; the other is an impossible mirror decoy!"
    override val modes = listOf(
        GameModeOption("mental", "Mental Rotation", "Shepard–Metzler 3D wireframe enantiomorph test."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val rotRange = when {
            skillLevel < 2.2f -> "40°–65°"
            skillLevel < 5.0f -> "75°–125°"
            skillLevel < 8.0f -> "120°–195°"
            else -> "145°–235°"
        }
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 7000L, 2000L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Rotation", rotRange),
            ParameterStat("Target pace", "${"%.1f".format(paceSec)}s"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val pts = listOf(
                Offset(size.width * 0.22f, size.height * 0.7f),
                Offset(size.width * 0.48f, size.height * 0.55f),
                Offset(size.width * 0.48f, size.height * 0.22f),
                Offset(size.width * 0.78f, size.height * 0.34f),
            )
            for (i in 0 until pts.size - 1) {
                drawLine(MindyColors.FlexMagenta, pts[i], pts[i + 1], 3.dp.toPx(), cap = StrokeCap.Round)
            }
            pts.forEach { drawCircle(MindyColors.TextPrimary, 3.5.dp.toPx(), it) }
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = RotateSolve3DController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as RotateSolve3DController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            GlowPill("REFERENCE SCULPTURE", MindyColors.FlexMagenta, selected = true)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ObsidianCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    cornerRadius = 22.dp,
                    borderColor = MindyColors.FlexMagenta.copy(alpha = 0.55f),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(MindyColors.FlexMagenta.copy(alpha = 0.14f), Color.Transparent),
                                ),
                            ),
                    ) {
                        WireframeArmCanvas(state.baseArm, yawDeg = 22f, pitchDeg = 18f, color = MindyColors.FlexMagenta)
                    }
                }
                EllipticalContactShadow(width = 210.dp, height = 20.dp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                listOf(Triple("A", state.optionAArm, state.optionAYawDeg) to true, Triple("B", state.optionBArm, state.optionBYawDeg) to false)
                    .forEach { (info, isA) ->
                        MachinedTouchPad(
                            accentColor = MindyColors.SpeedCyan,
                            onClick = { ctrl.pick(isA) },
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(0.95f),
                            cornerRadius = 20.dp,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp),
                            ) {
                                Text(info.first, style = MaterialTheme.typography.labelSmall, color = MindyColors.SpeedCyan)
                                WireframeArmCanvas(info.second, yawDeg = info.third, pitchDeg = 22f, color = MindyColors.SpeedCyan)
                            }
                        }
                    }
            }

            Text(
                state.lastFeedback,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.lastCorrect == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun WireframeArmCanvas(arm: List<Vec3>, yawDeg: Float, pitchDeg: Float, color: Color) {
    Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        if (arm.isEmpty()) return@Canvas
        val yaw = (yawDeg * PI / 180.0).toFloat()
        val pitch = (pitchDeg * PI / 180.0).toFloat()
        val scale = size.minDimension * 0.28f
        val origin = Offset(size.width / 2f, size.height / 2f)

        val projected = arm.map { v ->
            val rx = v.x * cos(yaw) - v.z * sin(yaw)
            val rz = v.x * sin(yaw) + v.z * cos(yaw)
            val ry = v.y * cos(pitch) - rz * sin(pitch)
            Offset(origin.x + rx * scale, origin.y - ry * scale)
        }
        for (i in 0 until projected.size - 1) {
            drawLine(color, projected[i], projected[i + 1], 7.dp.toPx(), cap = StrokeCap.Round)
            drawLine(MindyColors.TextPrimary.copy(alpha = 0.45f), projected[i], projected[i + 1], 2.dp.toPx(), cap = StrokeCap.Round)
        }
        projected.forEachIndexed { idx, pt ->
            drawCircle(if (idx == projected.lastIndex) MindyColors.MemoryAmber else MindyColors.TextPrimary, 5.dp.toPx(), pt)
        }
    }
}
